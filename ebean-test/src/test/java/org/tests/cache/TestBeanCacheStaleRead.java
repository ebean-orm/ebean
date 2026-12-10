package org.tests.cache;

import io.ebean.CacheMode;
import io.ebean.Database;
import io.ebean.datasource.DataSourceBuilder;
import io.ebean.event.BeanPostLoad;
import jakarta.persistence.OptimisticLockException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.tests.model.basic.EBasicVer;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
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
    EBasicVer bean = new EBasicVer("before");
    db.save(bean);
    Integer id = bean.getId();

    db.find(EBasicVer.class, id);
    db.cacheManager().clear(EBasicVer.class);

    // reader misses the bean cache, reads the row and is then held in postLoad
    postLoad.arm();
    Thread reader = new Thread(() -> db.find(EBasicVer.class, id));
    reader.start();
    assertThat(postLoad.awaitLoaded()).isTrue();

    // writer commits while the reader is held
    EBasicVer writer = db.find(EBasicVer.class).setBeanCacheMode(CacheMode.OFF).setId(id).findOne();
    writer.setName("after");
    db.save(writer);

    // reader resumes and attempts to put its (now stale) bean into the cache
    postLoad.release();
    reader.join(TimeUnit.SECONDS.toMillis(10));
    assertThat(reader.isAlive()).isFalse();

    EBasicVer found = db.find(EBasicVer.class, id);
    assertThat(found.getName()).isEqualTo("after");

    found.setName("after2");
    db.save(found);
  }

  @Test
  void optimisticLockOnUpdate_evictsStaleBeanCacheEntry() throws SQLException {
    EBasicVer bean = new EBasicVer("before");
    db.save(bean);
    Integer id = bean.getId();

    // populate the bean cache then change the row behind ebean's back
    db.find(EBasicVer.class, id);
    try (Connection connection = db.dataSource().getConnection();
         PreparedStatement stmt = connection.prepareStatement("update e_basicver set name = ?, last_update = current_timestamp where id = ?")) {
      stmt.setString(1, "external");
      stmt.setInt(2, id);
      assertThat(stmt.executeUpdate()).isEqualTo(1);
      connection.commit();
    }

    EBasicVer stale = db.find(EBasicVer.class, id);
    assertThat(stale.getName()).isEqualTo("before");

    stale.setName("fromStale");
    assertThatThrownBy(() -> db.save(stale)).isInstanceOf(OptimisticLockException.class);

    assertThat(db.find(EBasicVer.class, id).getName()).isEqualTo("external");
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
      .addClass(EBasicVer.class)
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
