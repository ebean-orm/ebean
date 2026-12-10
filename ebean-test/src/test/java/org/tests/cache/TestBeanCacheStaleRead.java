package org.tests.cache;

import io.ebean.CacheMode;
import io.ebean.Database;
import io.ebean.datasource.DataSourceBuilder;
import io.ebean.event.BeanPostLoad;
import jakarta.persistence.OptimisticLockException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.tests.model.basic.UUOne;
import org.tests.model.basic.UUTwo;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Bean cache must not keep a row that was read before a concurrent commit (#3910).
 */
class TestBeanCacheStaleRead {

  private static final GatedPostLoad postLoad = new GatedPostLoad();
  private static final Database db = createDatabase();

  @AfterAll
  static void shutdown() {
    db.shutdown();
  }

  @Test
  void findByIdMissOverlappingCommit_doesNotCacheStaleRow() throws Exception {
    UUOne bean = new UUOne("before", UUID.randomUUID());
    db.save(bean);
    UUID id = bean.getId();

    db.find(UUOne.class, id);
    db.cacheManager().clear(UUOne.class);

    // reader misses the bean cache, reads the row and is then held in postLoad
    postLoad.arm();
    Thread reader = new Thread(() -> db.find(UUOne.class, id));
    reader.start();
    assertThat(postLoad.awaitLoaded()).isTrue();

    // writer commits while the reader is held
    UUOne writer = db.find(UUOne.class).setBeanCacheMode(CacheMode.OFF).setId(id).findOne();
    writer.setName("after");
    db.save(writer);

    // reader resumes and attempts to put its (now stale) bean into the cache
    postLoad.release();
    reader.join(TimeUnit.SECONDS.toMillis(10));
    assertThat(reader.isAlive()).isFalse();

    UUOne found = db.find(UUOne.class, id);
    assertThat(found.getName()).isEqualTo("after");

    found.setName("after2");
    db.save(found);
  }

  @Test
  void optimisticLockOnUpdate_evictsStaleBeanCacheEntry() throws SQLException {
    UUOne bean = new UUOne("before", UUID.randomUUID());
    db.save(bean);
    UUID id = bean.getId();

    // populate the bean cache then change the row behind ebean's back
    db.find(UUOne.class, id);
    try (Connection connection = db.dataSource().getConnection();
         PreparedStatement stmt = connection.prepareStatement("update uuone set name = ?, version = version + 1 where id = ?")) {
      stmt.setString(1, "external");
      stmt.setObject(2, id);
      assertThat(stmt.executeUpdate()).isEqualTo(1);
      connection.commit();
    }

    UUOne stale = db.find(UUOne.class, id);
    assertThat(stale.getName()).isEqualTo("before");

    stale.setName("fromStale");
    assertThatThrownBy(() -> db.save(stale)).isInstanceOf(OptimisticLockException.class);

    assertThat(db.find(UUOne.class, id).getName()).isEqualTo("external");
  }

  private static Database createDatabase() {
    var dataSource = DataSourceBuilder.create()
      .url("jdbc:h2:mem:staleBeanCache")
      .username("sa")
      .password("")
      .driver("org.h2.Driver");

    return Database.builder()
      .name("h2_staleBeanCache")
      .dataSourceBuilder(dataSource)
      .defaultDatabase(false)
      .register(false)
      .ddlGenerate(true)
      .ddlRun(true)
      .ddlExtra(false)
      .addClass(UUOne.class)
      .addClass(UUTwo.class)
      .add(postLoad)
      .loadFromProperties()
      .build();
  }

  /**
   * Holds the next loaded bean in postLoad until released.
   */
  static final class GatedPostLoad implements BeanPostLoad {

    private final AtomicBoolean armed = new AtomicBoolean();
    private volatile CountDownLatch loaded;
    private volatile CountDownLatch gate;

    void arm() {
      loaded = new CountDownLatch(1);
      gate = new CountDownLatch(1);
      armed.set(true);
    }

    boolean awaitLoaded() throws InterruptedException {
      return loaded.await(10, TimeUnit.SECONDS);
    }

    void release() {
      gate.countDown();
    }

    @Override
    public boolean isRegisterFor(Class<?> cls) {
      return true;
    }

    @Override
    public void postLoad(Object bean) {
      if (armed.compareAndSet(true, false)) {
        loaded.countDown();
        try {
          gate.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
        }
      }
    }
  }
}
