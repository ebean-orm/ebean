package io.ebeaninternal.server.deploy;

import io.avaje.applog.AppLog;
import io.ebean.ImmutableBeanCache;
import io.ebean.bean.BeanCollection;
import io.ebean.bean.EntityBean;
import io.ebean.bean.EntityBeanIntercept;
import io.ebean.bean.PersistenceContext;
import io.ebean.cache.QueryCacheEntry;
import io.ebean.cache.ServerCache;
import io.ebeaninternal.api.*;
import io.ebeaninternal.api.TransactionEventTable.TableIUD;
import io.ebeaninternal.server.cache.*;
import io.ebeaninternal.server.core.CacheOptions;
import io.ebeaninternal.server.core.PersistRequest;
import io.ebeaninternal.server.core.PersistRequestBean;
import io.ebeaninternal.server.transaction.DefaultPersistenceContext;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static java.lang.System.Logger.Level.*;

/**
 * Helper for BeanDescriptor that manages the bean, query and collection caches.
 *
 * @param <T> The entity bean type
 */
abstract class BeanDescriptorCacheHelp<T> {

  private static final System.Logger log = CoreLog.internal;

  private static final System.Logger queryLog = AppLog.getLogger("io.ebean.cache.QUERY");
  private static final System.Logger beanLog = AppLog.getLogger("io.ebean.cache.BEAN");
  private static final System.Logger manyLog = AppLog.getLogger("io.ebean.cache.COLL");
  private static final System.Logger natLog = AppLog.getLogger("io.ebean.cache.NATKEY");
  /**
   * Recently committed update versions are kept for this long to reject stale puts.
   */
  private static final long GUARD_MAX_AGE_NANOS = TimeUnit.SECONDS.toNanos(30);
  private static final int GUARD_PRUNE_EVERY = 1000;

  final BeanDescriptor<T> desc;
  private final SpiCacheManager cacheManager;
  private final CacheOptions cacheOptions;
  /**
   * Flag indicating this bean has no relationships.
   */
  private final boolean cacheSharableBeans;
  private final boolean invalidateQueryCache;
  final Class<?> beanType;
  private final String cacheName;
  private final BeanPropertyAssocOne<?>[] propertiesOneImported;
  private final String[] naturalKey;
  private final boolean noCaching;
  private final SpiCacheControl cacheControl;
  private final SpiCacheRegion cacheRegion;
  private final Set<ImmutableCacheInvalidator> immutableCaches = ConcurrentHashMap.newKeySet();
  /**
   * Versions of recently committed updates keyed by cache key. Used to reject a bean cache
   * put of a bean that was read before a commit but is being put after it (stale read).
   */
  private final ConcurrentHashMap<String, VersionGuard> recentUpdates = new ConcurrentHashMap<>();
  private final AtomicInteger recentUpdateCount = new AtomicInteger();
  /**
   * Set to true if all persist changes need to notify the cache.
   */
  private boolean cacheNotifyOnAll;
  /**
   * Set to true if delete changes need to notify cache.
   */
  private boolean cacheNotifyOnDelete;
  /**
   * Set to true if this bean type has owning OneToOne properties pointing to cached targets.
   * When true, all persist events must evict the target bean caches regardless of whether
   * this bean type itself has a bean cache (bypasses the cacheRegion.isEnabled() gate).
   */
  private boolean cacheNotifyOneToOneOwner;

  static <T> BeanDescriptorCacheHelp<T> create(BeanDescriptor<T> desc, SpiCacheManager cacheManager, CacheOptions cacheOptions,
                                               boolean cacheSharableBeans, BeanPropertyAssocOne<?>[] propertiesOneImported) {
    if ((cacheOptions.isEnableQueryCache() || cacheOptions.isEnableBeanCache()) && cacheManager.isTenantPartitionedCache()) {
      return new BeanDescriptorCacheHelpPartitioned<>(desc, cacheManager, cacheOptions, cacheSharableBeans, propertiesOneImported);
    } else {
      return new BeanDescriptorCacheHelpFixed<>(desc, cacheManager, cacheOptions, cacheSharableBeans, propertiesOneImported);
    }
  }

  BeanDescriptorCacheHelp(BeanDescriptor<T> desc, SpiCacheManager cacheManager, CacheOptions cacheOptions,
                          boolean cacheSharableBeans, BeanPropertyAssocOne<?>[] propertiesOneImported) {
    this.desc = desc;
    this.beanType = desc.rootBeanType;
    this.cacheName = beanType.getSimpleName();
    this.cacheManager = cacheManager;
    this.cacheOptions = cacheOptions;
    this.invalidateQueryCache = cacheOptions.isInvalidateQueryCache();
    this.cacheSharableBeans = cacheSharableBeans;
    this.propertiesOneImported = propertiesOneImported;
    this.naturalKey = cacheOptions.getNaturalKey();
    this.noCaching = !cacheOptions.isEnableQueryCache() && !cacheOptions.isEnableBeanCache();
    if (noCaching) {
      this.cacheControl = DCacheControlNone.INSTANCE;
      this.cacheRegion = (invalidateQueryCache) ? cacheManager.getRegion(cacheOptions.getRegion()) : DCacheRegionNone.INSTANCE;
    } else {
      this.cacheRegion = cacheManager.getRegion(cacheOptions.getRegion());
      this.cacheControl = new DCacheControl(cacheRegion,
        cacheOptions.isEnableBeanCache(),
        cacheOptions.isEnableBeanCache() && cacheOptions.getNaturalKey() != null,
        cacheOptions.isEnableQueryCache());
    }
  }

  abstract boolean hasBeanCache();

  abstract boolean hasQueryCache();

  abstract ServerCache queryCache();

  abstract ServerCache naturalKeyCache();

  abstract ServerCache beanCache();

  /**
   * Derive the cache notify flags.
   */
  void deriveNotifyFlags() {
    cacheNotifyOnAll = (invalidateQueryCache || hasBeanCache() || hasQueryCache());
    cacheNotifyOnDelete = !cacheNotifyOnAll && isNotifyOnDeletes();
    cacheNotifyOneToOneOwner = hasOwningOneToOneWithCachedTarget();
    if (log.isLoggable(DEBUG)) {
      if (cacheNotifyOnAll || cacheNotifyOnDelete || cacheNotifyOneToOneOwner) {
        String notifyMode = cacheNotifyOnAll ? "All" : (cacheNotifyOnDelete ? "Delete" : "OneToOneOwner");
        log.log(DEBUG, "l2 caching on {0} - beanCaching:{1} queryCaching:{2} notifyMode:{3} ",
          desc.fullName(), isBeanCaching(), isQueryCaching(), notifyMode);
      }
    }
  }

  private boolean hasOwningOneToOneWithCachedTarget() {
    for (BeanPropertyAssocOne<?> imported : propertiesOneImported) {
      if (imported.isCacheNotifyOwningOneToOne()) {
        return true;
      }
    }
    return false;
  }

  /**
   * Return true if there is an imported bi-directional relationship to a bea
   * that does have bean caching enabled.
   */
  private boolean isNotifyOnDeletes() {
    for (BeanPropertyAssocOne<?> imported : propertiesOneImported) {
      if (imported.isCacheNotifyRelationship()) {
        return true;
      }
    }
    return false;
  }

  /**
   * Return true if the persist request needs to notify the cache.
   */
  boolean isCacheNotify(PersistRequest.Type type) {
    if (hasImmutableCaches()) {
      return true;
    }
    if (cacheNotifyOneToOneOwner) {
      return true;
    }
    return cacheRegion.isEnabled()
      && (cacheNotifyOnAll || cacheNotifyOnDelete && (type == PersistRequest.Type.DELETE || type == PersistRequest.Type.DELETE_PERMANENT));
  }

  /**
   * Return true if there is currently query caching for this type of bean.
   */
  boolean isQueryCaching() {
    return cacheControl.isQueryCaching();
  }

  /**
   * Return true if there is currently bean caching for this type of bean.
   */
  boolean isBeanCaching() {
    return cacheControl.isBeanCaching();
  }

  /**
   * Return true if there is natural key caching for this type of bean.
   */
  boolean isNaturalKeyCaching() {
    return cacheControl.isNaturalKeyCaching();
  }

  /**
   * Return true if there is bean or query caching on this type.
   */
  boolean isCaching() {
    return cacheControl.isCaching();
  }

  /**
   * Return the natural key properties.
   */
  String[] getNaturalKey() {
    return naturalKey;
  }

  CacheOptions getCacheOptions() {
    return cacheOptions;
  }

  /**
   * Clear the query cache.
   */
  void queryCacheClear() {
    if (hasQueryCache()) {
      if (queryLog.isLoggable(DEBUG)) {
        queryLog.log(DEBUG, "   CLEAR {0}", cacheName);
      }
      queryCache().clear();
    }
  }

  /**
   * Add query cache clear to the changeSet.
   */
  private void queryCacheClear(CacheChangeSet changeSet) {
    if (hasQueryCache()) {
      changeSet.addClearQuery(desc);
    }
  }

  /**
   * Get a query result from the query cache.
   */
  Object queryCacheGet(Object id) {
    if (!hasQueryCache()) {
      throw new IllegalStateException("No query cache enabled on " + desc + ". Need explicit @Cache(enableQueryCache=true)");
    }
    Object queryResult = queryCache().get(id);
    if (queryLog.isLoggable(DEBUG)) {
      if (queryResult == null) {
        queryLog.log(DEBUG, "   GET {0}({1}) - cache miss", cacheName, id);
      } else {
        queryLog.log(DEBUG, "   GET {0}({1}) - hit", cacheName, id);
      }
    }
    return queryResult;
  }

  /**
   * Put a query result into the query cache.
   */
  void queryCachePut(Object id, QueryCacheEntry entry) {
    if (!hasQueryCache()) {
      throw new IllegalStateException("No query cache enabled on " + desc + ". Need explicit @Cache(enableQueryCache=true)");
    }
    if (queryLog.isLoggable(DEBUG)) {
      queryLog.log(DEBUG, "   PUT {0}({1})", cacheName, id);
    }
    queryCache().put(id, entry);
  }

  void manyPropRemove(String propertyName, String parentKey) {
    ServerCache collectionIdsCache = cacheManager.getCollectionIdsCache(beanType, propertyName);
    if (manyLog.isLoggable(TRACE)) {
      manyLog.log(TRACE, "   REMOVE {0}({1}).{2}", cacheName, parentKey, propertyName);
    }
    collectionIdsCache.remove(parentKey);
  }

  void manyPropClear(String propertyName) {
    ServerCache collectionIdsCache = cacheManager.getCollectionIdsCache(beanType, propertyName);
    if (manyLog.isLoggable(DEBUG)) {
      manyLog.log(DEBUG, "   CLEAR {0}(*).{1} ", cacheName, propertyName);
    }
    collectionIdsCache.clear();
  }

  /**
   * Return the CachedManyIds for a given bean many property. Returns null if not in the cache.
   */
  private CachedManyIds manyPropGet(String propertyName, String parentKey) {
    ServerCache collectionIdsCache = cacheManager.getCollectionIdsCache(beanType, propertyName);
    CachedManyIds entry = (CachedManyIds) collectionIdsCache.get(parentKey);
    if (entry == null) {
      if (manyLog.isLoggable(TRACE)) {
        manyLog.log(TRACE, "   GET {0}({1}).{2} - cache miss", cacheName, parentKey, propertyName);
      }
    } else if (manyLog.isLoggable(DEBUG)) {
      manyLog.log(DEBUG, "   GET {0}({1}).{2} - hit", cacheName, parentKey, propertyName);
    }
    return entry;
  }

  /**
   * Try to load the bean collection from cache return true if successful.
   */
  boolean manyPropLoad(BeanPropertyAssocMany<?> many, BeanCollection<?> bc, String parentKey) {
    if (many.isElementCollection()) {
      // held as part of the bean cache so skip
      return false;
    }
    CachedManyIds entry = manyPropGet(many.name(), parentKey);
    if (entry == null) {
      // not in cache so return unsuccessful
      return false;
    }
    EntityBean ownerBean = bc.owner();
    EntityBeanIntercept ebi = ownerBean._ebean_getIntercept();
    PersistenceContext persistenceContext = ebi.persistenceContext();
    BeanDescriptor<?> targetDescriptor = many.targetDescriptor();

    List<Object> idList = entry.getIdList();
    bc.checkEmptyLazyLoad();
    int i = 0;
    for (Object id : idList) {
      final EntityBean ref = targetDescriptor.createReference(persistenceContext, id);
      if (many.hasOrderColumn()) {
        ref._ebean_getIntercept().setSortOrder(++i);
      }
      many.add(bc, ref);
    }
    return true;
  }

  /**
   * Put the beanCollection into the cache.
   */
  void manyPropPut(BeanPropertyAssocMany<?> many, Object details, String parentKey) {
    if (many.isElementCollection()) {
      CachedBeanData data = (CachedBeanData) beanCache().get(parentKey);
      if (data != null) {
        try {
          // add as JSON to bean cache
          String asJson = many.jsonWriteCollection(details);
          Map<String, Object> changes = new HashMap<>();
          changes.put(many.name(), asJson);

          CachedBeanData newData = data.update(changes, data.getVersion());
          if (beanLog.isLoggable(DEBUG)) {
            beanLog.log(DEBUG, "   UPDATE {0}({1})  changes:{2}", cacheName, parentKey, changes);
          }
          beanCache().put(parentKey, newData);
        } catch (IOException e) {
          log.log(ERROR, "Error updating L2 cache", e);
        }
      }
    } else {
      CachedManyIds entry = createManyIds(many, details);
      if (entry != null) {
        cachePutManyIds(many.name(), parentKey, entry);
      }
    }
  }

  void cachePutManyIds(String manyName, String parentKey, CachedManyIds entry) {
    ServerCache collectionIdsCache = cacheManager.getCollectionIdsCache(beanType, manyName);
    if (manyLog.isLoggable(DEBUG)) {
      manyLog.log(DEBUG, "   PUT {0}({1}).{2} - ids:{3}", cacheName, parentKey, manyName, entry);
    }
    collectionIdsCache.put(parentKey, entry);
  }

  private CachedManyIds createManyIds(BeanPropertyAssocMany<?> many, Object details) {
    Collection<?> actualDetails = BeanCollectionUtil.getActualDetails(details);
    if (actualDetails == null) {
      return null;
    }

    BeanDescriptor<?> targetDescriptor = many.targetDescriptor();
    List<Object> idList = new ArrayList<>(actualDetails.size());
    for (Object bean : actualDetails) {
      idList.add(targetDescriptor.id(bean));
    }
    return new CachedManyIds(idList);
  }

  /**
   * Hit the bean cache with the given ids returning the hits.
   */
  BeanCacheResult<T> cacheIdLookup(PersistenceContext context, boolean unmodifiable, Collection<?> ids) {
    if (ids.isEmpty()) {
      return new BeanCacheResult<>();
    }
    // map cacheKey -> original id to support type coercion
    Map<Object, Object> keyToOriginalId = new HashMap<>(ids.size());
    for (Object id : ids) {
      keyToOriginalId.put(desc.cacheKey(id), id);
    }
    Map<Object, Object> beanDataMap = beanCache().getAll(keyToOriginalId.keySet());
    if (beanLog.isLoggable(TRACE)) {
      beanLog.log(TRACE, "   MGET {0}({1}) - hits:{2}", cacheName, ids, beanDataMap.keySet());
    }
    BeanCacheResult<T> result = new BeanCacheResult<>();
    for (Map.Entry<Object, Object> entry : beanDataMap.entrySet()) {
      CachedBeanData cachedBeanData = (CachedBeanData) entry.getValue();
      T bean = convertToBean(entry.getKey(), unmodifiable, context, cachedBeanData);
      Object originalId = keyToOriginalId.get(entry.getKey());
      result.add(bean, originalId != null ? originalId : desc.id(bean));
    }
    return result;
  }

  /**
   * Use natural keys to hit the bean cache and return resulting hits.
   */
  BeanCacheResult<T> naturalKeyLookup(PersistenceContext context, boolean unmodifiable, Set<Object> keys) {
    if (context == null) {
      context = new DefaultPersistenceContext();
    }

    // naturalKey -> Id map
    Map<Object, Object> naturalKeyMap = naturalKeyCache().getAll(keys);
    if (natLog.isLoggable(TRACE)) {
      natLog.log(TRACE, " MLOOKUP {0}({1}) - hits:{2}", cacheName, keys, naturalKeyMap);
    }

    BeanCacheResult<T> result = new BeanCacheResult<>();
    if (naturalKeyMap.isEmpty()) {
      return result;
    }

    // create reverse id -> natural key map
    Map<Object, Object> reverseMap = new HashMap<>();
    for (Map.Entry<Object, Object> entry : naturalKeyMap.entrySet()) {
      reverseMap.put(entry.getValue(), entry.getKey());
    }

    Set<Object> ids = new HashSet<>(naturalKeyMap.values());
    Map<Object, Object> beanDataMap = beanCache().getAll(ids);
    if (beanLog.isLoggable(TRACE)) {
      beanLog.log(TRACE, "   MGET {0}({1}) - hits:{2}", cacheName, ids, beanDataMap.keySet());
    }
    // process the hits into beans etc
    for (Map.Entry<Object, Object> entry : beanDataMap.entrySet()) {
      Object id = entry.getKey();
      CachedBeanData cachedBeanData = (CachedBeanData) entry.getValue();
      T bean = convertToBean(id, unmodifiable, context, cachedBeanData);
      Object naturalKey = reverseMap.get(id);
      result.add(bean, naturalKey);
    }
    return result;
  }

  /**
   * For a bean built from the cache this sets up its persistence context for future lazy loading etc.
   */
  private void setupContext(Object bean, PersistenceContext context) {
    if (context == null) {
      context = new DefaultPersistenceContext();
    }
    // Not using a loadContext for beans coming out of L2 cache
    // so that means no batch lazy loading for these beans
    EntityBean entityBean = (EntityBean) bean;
    EntityBeanIntercept ebi = entityBean._ebean_getIntercept();
    ebi.setPersistenceContext(context);
    Object id = desc.getId(entityBean);
    desc.contextPut(context, id, bean);
  }

  /**
   * Clear the bean cache.
   */
  void beanCacheClear() {
    if (hasBeanCache()) {
      if (beanLog.isLoggable(DEBUG)) {
        beanLog.log(DEBUG, "   CLEAR {0}", cacheName);
      }
      beanCache().clear();
    }
  }

  CachedBeanData beanExtractData(BeanDescriptor<?> targetDesc, EntityBean bean) {
    return CachedBeanDataFromBean.extract(targetDesc, bean);
  }

  void beanPutAll(Collection<EntityBean> beans) {
    if (desc.inheritInfo != null) {
      Class<?> aClass = theClassOf(beans);
      // check if all beans have the same class
      for (EntityBean bean : beans) {
        if (!bean.getClass().equals(aClass)) {
          aClass = null;
          break;
        }
      }
      if (aClass == null) {
        // there are different bean types in the collection, so we add one by one to the cache
        for (EntityBean bean : beans) {
          desc.descOf(bean.getClass()).cacheBeanPutDirect(bean);
        }
      } else {
        desc.descOf(aClass).cacheBeanPutAllDirect(beans);
      }
    } else {
      beanCachePutAllDirect(beans);
    }
  }

  private Class<?> theClassOf(Collection<EntityBean> beans) {
    if (beans instanceof List) {
      return ((List<?>) beans).get(0).getClass();
    }
    return beans.iterator().next().getClass();
  }

  /**
   * Put a bean into the bean cache.
   */
  void beanCachePut(EntityBean bean) {
    if (desc.inheritInfo != null) {
      desc.descOf(bean.getClass()).cacheBeanPutDirect(bean);
    } else {
      beanCachePutDirect(bean);
    }
  }

  void beanCachePutAllDirect(Collection<EntityBean> beans) {
    Map<Object, Object> natKeys = null;
    if (naturalKey != null) {
      natKeys = new LinkedHashMap<>();
    }

    Map<Object, Object> map = new LinkedHashMap<>();
    for (EntityBean bean : beans) {
      CachedBeanData beanData = beanExtractData(desc, bean);
      String key = desc.cacheKeyForBean(bean);
      if (isStalePut(key, beanData)) {
        continue;
      }
      map.put(key, beanData);
      if (naturalKey != null) {
        Object naturalKey = calculateNaturalKey(beanData);
        if (naturalKey != null) {
          natKeys.put(naturalKey, key);
        }
      }
    }
    if (map.isEmpty()) {
      return;
    }
    if (beanLog.isLoggable(DEBUG)) {
      beanLog.log(DEBUG, "   MPUT {0}({1})", cacheName, map.keySet());
    }
    beanCache().putAll(map);

    if (natKeys != null && !natKeys.isEmpty()) {
      if (natLog.isLoggable(DEBUG)) {
        natLog.log(DEBUG, " MPUT {0}({1}, {2})", cacheName, Arrays.toString(naturalKey), natKeys.keySet());
      }
      naturalKeyCache().putAll(natKeys);
    }
  }

  /**
   * Put the bean into the bean cache.
   */
  void beanCachePutDirect(EntityBean bean) {
    CachedBeanData beanData = beanExtractData(desc, bean);
    String key = desc.cacheKeyForBean(bean);
    if (isStalePut(key, beanData)) {
      return;
    }
    if (beanLog.isLoggable(DEBUG)) {
      beanLog.log(DEBUG, "   PUT {0}({1}) data:{2}", cacheName, key, beanData);
    }
    beanCache().put(key, beanData);
    if (naturalKey != null) {
      String naturalKey = calculateNaturalKey(beanData);
      if (naturalKey != null) {
        if (natLog.isLoggable(DEBUG)) {
          natLog.log(DEBUG, " PUT {0}({1}, {2})", cacheName, naturalKey, key);
        }
        naturalKeyCache().put(naturalKey, key);
      }
    }
  }

  /**
   * Return true if the bean data is older than a recently committed update for the same key.
   * <p>
   * This happens when a bean was read from the database before a transaction updating it
   * committed but is being put into the cache after that commit. Putting it would cache the
   * old row (and any update made from that cached bean fails with OptimisticLockException).
   * Only detectable when the bean type has a version property.
   */
  private boolean isStalePut(String key, CachedBeanData beanData) {
    if (recentUpdates.isEmpty()) {
      return false;
    }
    final long version = beanData.getVersion();
    if (version == 0) {
      return false;
    }
    final VersionGuard guard = recentUpdates.get(key);
    if (guard != null && guard.version > version) {
      if (beanLog.isLoggable(DEBUG)) {
        beanLog.log(DEBUG, "   SKIP PUT {0}({1}) - stale version:{2} committed:{3}", cacheName, key, version, guard.version);
      }
      return true;
    }
    return false;
  }

  /**
   * Remember the version of a committed update so that stale puts for the key can be rejected.
   */
  private void recordUpdate(String key, long version) {
    recentUpdates.put(key, new VersionGuard(version, System.nanoTime()));
    if (recentUpdateCount.incrementAndGet() % GUARD_PRUNE_EVERY == 0) {
      final long expiredBefore = System.nanoTime() - GUARD_MAX_AGE_NANOS;
      recentUpdates.values().removeIf(entry -> entry.nanoTime - expiredBefore < 0);
    }
  }

  private static final class VersionGuard {
    final long version;
    final long nanoTime;

    VersionGuard(long version, long nanoTime) {
      this.version = version;
      this.nanoTime = nanoTime;
    }
  }

  private String calculateNaturalKey(CachedBeanData beanData) {
    if (naturalKey.length == 1) {
      Object data = beanData.getData(naturalKey[0]);
      return (data == null) ? null : data.toString();
    }
    StringBuilder sb = new StringBuilder();
    for (String key : naturalKey) {
      Object val = beanData.getData(key);
      if (val == null) {
        return null;
      }
      sb.append(val).append(';');
    }
    return sb.toString();
  }

  CachedBeanData beanCacheGetData(String key) {
    return (CachedBeanData) beanCache().get(key);
  }

  T beanCacheGet(String key, boolean unmodifiable, PersistenceContext context) {
    T bean = beanCacheGetInternal(key, unmodifiable, context);
    if (bean != null && !unmodifiable) {
      setupContext(bean, context);
    }
    return bean;
  }

  /**
   * Return a bean from the bean cache.
   */
  private T beanCacheGetInternal(String key, boolean unmodifiable, PersistenceContext context) {
    CachedBeanData data = (CachedBeanData) beanCache().get(key);
    if (data == null) {
      if (beanLog.isLoggable(TRACE)) {
        beanLog.log(TRACE, "   GET {0}({1}) - cache miss", cacheName, key);
      }
      return null;
    }
    if (beanLog.isLoggable(TRACE)) {
      beanLog.log(TRACE, "   GET {0}({1}) - hit", cacheName, key);
    }
    return convertToBean(key, unmodifiable, context, data);
  }

  @SuppressWarnings("unchecked")
  private T convertToBean(Object id, boolean unmodifiable, PersistenceContext context, CachedBeanData data) {
    if (cacheSharableBeans && unmodifiable) {
      Object bean = data.getSharableBean();
      if (bean != null) {
        if (beanLog.isLoggable(TRACE)) {
          beanLog.log(TRACE, "   GET {0}({1}) - hit shared bean", cacheName, id);
        }
        if (desc.isReadAuditing()) {
          desc.readAuditBean("l2", "", bean);
        }
        return (T) bean;
      }
    }
    return (T) loadBean(id, unmodifiable, data, context);
  }

  /**
   * Load the entity bean taking into account inheritance.
   */
  private EntityBean loadBean(Object id, boolean unmodifiable, CachedBeanData data, PersistenceContext context) {
    String discValue = data.getDiscValue();
    if (discValue == null) {
      return loadBeanDirect(id, unmodifiable, data, context);
    } else {
      return rootDescriptor(discValue).cacheBeanLoadDirect(id, unmodifiable, data, context);
    }
  }

  /**
   * Return the root BeanDescriptor for inheritance.
   */
  private BeanDescriptor<?> rootDescriptor(String discValue) {
    return desc.inheritInfo.readType(discValue).desc();
  }

  /**
   * Load the entity bean from cache data given this is the root bean type.
   */
  EntityBean loadBeanDirect(Object id, boolean unmodifiable, CachedBeanData data, PersistenceContext context) {
    id = desc.convertId(id);
    EntityBean bean = context == null ? null : (EntityBean) desc.contextGet(context, id);
    if (bean == null) {
      bean = desc.createEntityBean2(unmodifiable);
      desc.setId(id, bean);
      if (context == null) {
        // a context is required to resolve @ManyToOne references when converting
        // the cached data to the bean - even for unmodifiable beans (which are
        // not themselves registered in the persistence context)
        context = new DefaultPersistenceContext();
      }
      if (!unmodifiable) {
        desc.contextPut(context, id, bean);
        EntityBeanIntercept ebi = bean._ebean_getIntercept();
        ebi.setPersistenceContext(context);
        // Not using loadContext here so no batch lazy loading for these beans
        ebi.setBeanLoader(desc.l2BeanLoader());
      }
    }

    CachedBeanDataToBean.load(desc, bean, data, context);
    if (desc.isReadAuditing()) {
      desc.readAuditBean("l2", "", bean);
    }
    return bean;
  }

  /**
   * Load the embedded bean checking for inheritance.
   */
  EntityBean embeddedBeanLoad(CachedBeanData data, PersistenceContext context) {
    String discValue = data.getDiscValue();
    if (discValue == null) {
      return embeddedBeanLoadDirect(data, context);
    } else {
      return rootDescriptor(discValue).cacheEmbeddedBeanLoadDirect(data, context);
    }
  }

  /**
   * Load the embedded bean given this is the bean type.
   */
  EntityBean embeddedBeanLoadDirect(CachedBeanData data, PersistenceContext context) {
    EntityBean bean = desc.createEntityBean();
    CachedBeanDataToBean.load(desc, bean, data, context);
    return bean;
  }

  /**
   * Remove a bean from the cache given its Id.
   */
  void beanCacheRemove(String key) {
    if (hasBeanCache()) {
      if (beanLog.isLoggable(DEBUG)) {
        beanLog.log(DEBUG, "   REMOVE {0}({1})", cacheName, key);
      }
      beanCache().remove(key);
    }
  }

  void beanCacheApplyInvalidate(Collection<String> keys) {
    if (hasBeanCache()) {
      if (beanLog.isLoggable(DEBUG)) {
        beanLog.log(DEBUG, "   MREMOVE {0}({1})", cacheName, keys);
      }
      beanCache().removeAll(new HashSet<>(keys));
    }
    for (BeanPropertyAssocOne<?> imported : propertiesOneImported) {
      imported.cacheClear();
    }
  }

  /**
   * Load a batch of entities from L2 bean cache checking the lazy loaded property is loaded.
   */
  Set<EntityBeanIntercept> beanCacheLoadAll(Set<EntityBeanIntercept> batch, PersistenceContext context, int lazyLoadProperty, String propertyName) {
    Map<Object, EntityBeanIntercept> ebis = new HashMap<>();
    for (EntityBeanIntercept ebi : batch) {
      ebis.put(desc.cacheKeyForBean(ebi.owner()), ebi);
    }

    Map<Object, Object> hits = beanCache().getAll(ebis.keySet());
    if (beanLog.isLoggable(TRACE)) {
      beanLog.log(TRACE, "   MLOAD {0}({1}) - got hits ({2})", cacheName, ebis.keySet(), hits.size());
    }

    Set<EntityBeanIntercept> loaded = new HashSet<>();
    for (Map.Entry<Object, Object> hit : hits.entrySet()) {
      Object key = hit.getKey();
      EntityBeanIntercept ebi = ebis.remove(key);
      CachedBeanData cacheData = (CachedBeanData) hit.getValue();

      if (lazyLoadProperty > -1 && !cacheData.isLoaded(propertyName)) {
        if (beanLog.isLoggable(TRACE)) {
          beanLog.log(TRACE, "   load {0}({1}) - cache miss on property({2})", cacheName, key, propertyName);
        }
      } else {
        CachedBeanDataToBean.load(desc, ebi.owner(), cacheData, context);
        loaded.add(ebi);
        if (beanLog.isLoggable(DEBUG)) {
          beanLog.log(DEBUG, "   load {0}({1}) - hit", cacheName, key);
        }
      }
    }
    if (!ebis.isEmpty() && beanLog.isLoggable(TRACE)) {
      beanLog.log(TRACE, "   load {0}({1}) - cache miss", cacheName, ebis.keySet());
    }
    return loaded;
  }

  /**
   * Returns true if it managed to populate/load the single bean from the cache.
   */
  boolean beanCacheLoad(EntityBean bean, EntityBeanIntercept ebi, String key, PersistenceContext context) {
    CachedBeanData cacheData = (CachedBeanData) beanCache().get(key);
    if (cacheData == null) {
      if (beanLog.isLoggable(TRACE)) {
        beanLog.log(TRACE, "   LOAD {0}({1}) - cache miss", cacheName, key);
      }
      return false;
    }
    int lazyLoadProperty = ebi.lazyLoadPropertyIndex();
    if (lazyLoadProperty > -1 && !cacheData.isLoaded(ebi.lazyLoadProperty())) {
      if (beanLog.isLoggable(TRACE)) {
        beanLog.log(TRACE, "   LOAD {0}({1}) - cache miss on property({2})", cacheName, key, ebi.lazyLoadProperty());
      }
      return false;
    }
    CachedBeanDataToBean.load(desc, bean, cacheData, context);
    if (beanLog.isLoggable(DEBUG)) {
      beanLog.log(DEBUG, "   LOAD {0}({1}) - hit", cacheName, key);
    }
    return true;
  }

  void cacheUpdateQuery(boolean update, SpiTransaction transaction) {
    if (invalidateQueryCache || cacheNotifyOnAll || cacheNotifyOneToOneOwner || (!update && cacheNotifyOnDelete)) {
      transaction.event().add(desc.baseTable(), false, update, !update);
    }
  }

  /**
   * Add appropriate cache changes to support delete by id.
   */
  void persistDeleteIds(Collection<Object> ids, CacheChangeSet changeSet) {
    if (hasImmutableCaches()) {
      changeSet.addImmutableRemoveMany(desc, ids);
    }
    if (invalidateQueryCache) {
      changeSet.addInvalidate(desc);
    } else {
      queryCacheClear(changeSet);
      if (hasBeanCache()) {
        changeSet.addBeanRemoveMany(desc, ids);
      }
      cacheDeleteImported(true, null, changeSet);
      cacheClearImportedOneToOne(changeSet);
    }
  }

  /**
   * Add appropriate cache changes to support delete bean.
   */
  void persistDelete(Object id, PersistRequestBean<T> deleteRequest, CacheChangeSet changeSet) {
    if (hasImmutableCaches()) {
      changeSet.addImmutableRemove(desc, id);
    }
    if (invalidateQueryCache) {
      changeSet.addInvalidate(desc);
    } else {
      queryCacheClear(changeSet);
      if (hasBeanCache()) {
        changeSet.addBeanRemove(desc, id);
      }
      cacheDeleteImported(true, deleteRequest.entityBean(), changeSet);
      cacheDeleteImportedOneToOne(deleteRequest.entityBean(), changeSet);
    }
  }

  /**
   * Add appropriate cache changes to support insert.
   */
  void persistInsert(PersistRequestBean<T> insertRequest, CacheChangeSet changeSet) {
    if (invalidateQueryCache) {
      changeSet.addInvalidate(desc);
    } else {
      queryCacheClear(changeSet);
      cacheDeleteImported(false, insertRequest.entityBean(), changeSet);
      cacheDeleteImportedOneToOne(insertRequest.entityBean(), changeSet);
      changeSet.addBeanInsert(desc.baseTable());
    }
  }

  private void cacheDeleteImported(boolean clear, EntityBean entityBean, CacheChangeSet changeSet) {
    for (BeanPropertyAssocOne<?> imported : propertiesOneImported) {
      imported.cacheDelete(clear, entityBean, changeSet);
    }
  }

  /**
   * Evict the target bean cache for each owning OneToOne property on insert or delete.
   */
  private void cacheDeleteImportedOneToOne(EntityBean entityBean, CacheChangeSet changeSet) {
    for (BeanPropertyAssocOne<?> imported : propertiesOneImported) {
      imported.cacheDeleteOneToOneOwned(entityBean, changeSet);
    }
  }

  /**
   * Clear the target bean cache for each owning OneToOne property on bulk delete-by-ids.
   */
  private void cacheClearImportedOneToOne(CacheChangeSet changeSet) {
    for (BeanPropertyAssocOne<?> imported : propertiesOneImported) {
      imported.cacheClearOneToOneOwned(changeSet);
    }
  }

  /**
   * Evict inverse caches for any imported FK properties whose value changed in this update.
   * Handles collection-ids caches (ManyToOne FK reassignment) and bean caches (owning OneToOne FK change).
   */
  private void cacheUpdateImportedFKs(PersistRequestBean<T> updateRequest, CacheChangeSet changeSet) {
    boolean[] dirty = updateRequest.dirtyProperties();
    if (dirty == null) {
      return;
    }
    EntityBean entityBean = updateRequest.entityBean();
    for (BeanPropertyAssocOne<?> imported : propertiesOneImported) {
      int propIdx = imported.propertyIndex();
      if (propIdx < dirty.length && dirty[propIdx]) {
        imported.cacheUpdateFKchange(entityBean, updateRequest.origValue(imported), changeSet);
      }
    }
  }

  /**
   * Add appropriate changes to support update.
   */
  void persistUpdate(Object id, PersistRequestBean<T> updateRequest, CacheChangeSet changeSet) {
    if (hasImmutableCaches()) {
      changeSet.addImmutableRemove(desc, id);
    }
    if (invalidateQueryCache) {
      changeSet.addInvalidate(desc);

    } else {
      queryCacheClear(changeSet);
      cacheUpdateImportedFKs(updateRequest, changeSet);
      if (!hasBeanCache()) {
        // query caching only
        return;
      }
      List<BeanPropertyAssocMany<?>> manyCollections = updateRequest.updatedManyForL2Cache();
      if (manyCollections != null) {
        for (BeanPropertyAssocMany<?> many : manyCollections) {
          Object details = many.getValue(updateRequest.entityBean());
          CachedManyIds entry = createManyIds(many, details);
          if (entry != null) {
            final String parentKey = desc.cacheKey(id);
            changeSet.addManyPut(desc, many.name(), parentKey, entry);
          }
        }
      }
      updateRequest.addBeanUpdate(changeSet);
    }
  }

  /**
   * Invalidate parts of cache due to SqlUpdate or external modification etc.
   */
  void persistTableIUD(TableIUD tableIUD, CacheChangeSet changeSet) {
    if (hasImmutableCaches() && tableIUD.isUpdateOrDelete()) {
      changeSet.addImmutableClear(desc);
    }
    if (invalidateQueryCache) {
      changeSet.addInvalidate(desc);
      return;
    }
    if (noCaching && !cacheNotifyOneToOneOwner) {
      return;
    }
    if (!noCaching) {
      changeSet.addClearQuery(desc);
      // inserts don't invalidate the bean cache
      if (tableIUD.isUpdateOrDelete()) {
        changeSet.addClearBean(desc);
      }
    }
    // any change invalidates the collection IDs cache and owning OneToOne target bean caches
    for (BeanPropertyAssocOne<?> imported : propertiesOneImported) {
      imported.cacheClear(changeSet);
    }
  }

  void cacheNaturalKeyPut(String key, String newKey) {
    if (newKey != null) {
      naturalKeyCache().put(newKey, key);
    }
  }

  /**
   * Apply changes to the bean cache entry.
   */
  void cacheBeanUpdate(String key, Map<String, Object> changes, boolean updateNaturalKey, long version) {
    if (version > 0) {
      recordUpdate(key, version);
    }
    ServerCache cache = beanCache();
    CachedBeanData existingData = (CachedBeanData) cache.get(key);
    if (existingData != null) {
      long currentVersion = existingData.getVersion();
      if (version > 0 && version < currentVersion) {
        if (beanLog.isLoggable(DEBUG)) {
          beanLog.log(DEBUG, "   REMOVE {0}({1}) - version conflict old:{2} new:{3}", cacheName, key, currentVersion, version);
        }
        cache.remove(key);
      } else {
        if (version == 0) {
          version = currentVersion;
        }
        CachedBeanData newData = existingData.update(changes, version);
        if (beanLog.isLoggable(DEBUG)) {
          beanLog.log(DEBUG, "   UPDATE {0}({1})  changes:{2}", cacheName, key, changes);
        }
        cache.put(key, newData);
      }
      if (updateNaturalKey) {
        Object oldKey = calculateNaturalKey(existingData);
        if (oldKey != null) {
          if (natLog.isLoggable(DEBUG)) {
            natLog.log(DEBUG, ".. update {0} REMOVE({1}) - old key for ({2})", cacheName, oldKey, key);
          }
          naturalKeyCache().remove(oldKey);
        }
      }
    }
  }

  void registerImmutableCache(ImmutableBeanCache<?> beanCache) {
    if (beanCache instanceof ImmutableCacheInvalidator) {
      immutableCaches.add((ImmutableCacheInvalidator) beanCache);
    }
  }

  boolean hasImmutableCaches() {
    return !immutableCaches.isEmpty();
  }

  void clearImmutableCaches() {
    for (ImmutableCacheInvalidator immutableCache : immutableCaches) {
      immutableCache.clear();
    }
  }

  void removeImmutableCacheByIds(Collection<Object> ids) {
    if (ids == null || ids.isEmpty()) {
      return;
    }
    for (ImmutableCacheInvalidator immutableCache : immutableCaches) {
      immutableCache.removeAll(ids);
    }
  }

}
