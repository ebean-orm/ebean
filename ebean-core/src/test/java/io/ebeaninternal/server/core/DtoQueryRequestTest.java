package io.ebeaninternal.server.core;

import io.ebean.Database;
import io.ebean.config.SlowQueryEvent;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class DtoQueryRequestTest {

  @Test
  void slowNativeQueriesReportMaterializedRows() throws SQLException {
    List<SlowQueryEvent> events = runQueries(1);
    assertEquals(2, events.size());
    SlowQueryEvent list = events.get(0);
    assertEquals("ids", list.getLabel());
    assertEquals(2, list.getRowCount());
    assertTrue(list.getTimeMillis() >= 1);
    assertTrue(list.getSql().contains("x >= ?"));
    assertTrue(list.getBindParams().isEmpty());
    assertEquals("single", events.get(1).getLabel());
    assertEquals(1, events.get(1).getRowCount());
  }

  @Test
  void disabledSlowQueryListener() throws SQLException {
    assertTrue(runQueries(0).isEmpty());
  }

  private List<SlowQueryEvent> runQueries(long threshold) throws SQLException {
    List<SlowQueryEvent> events = new ArrayList<>();
    JdbcDataSource source = new JdbcDataSource();
    source.setURL("jdbc:h2:mem:slowDto");
    try (var connection = source.getConnection(); var statement = connection.createStatement()) {
      statement.execute("create alias slow_id for '" + DtoQueryRequestTest.class.getName() + ".slowId'");
      Database db = Database.builder().name("slowDto").register(false).defaultDatabase(false)
        .disableClasspathSearch(true).dataSource(source)
        .slowQueryMillis(threshold).slowQueryListener(events::add).build();
      try {
        String sql = "select slow_id(x) as id from system_range(1, 3) where x >= :min";
        assertEquals(2, db.findDto(IdRow.class, sql).setParameter("min", 2).setLabel("ids").findList().size());
        assertEquals(3, db.findDto(IdRow.class, sql).setParameter("min", 3).setLabel("single").findOne().id);
        db.findDto(IdRow.class, sql).setParameter("min", 1).findEach(row -> {});
      } finally {
        db.shutdown();
      }
    }
    return events;
  }

  // Called by H2 so the delay is part of SQL execution.
  public static long slowId(long id) throws InterruptedException {
    Thread.sleep(5);
    return id;
  }

  public static class IdRow {
    final long id;

    public IdRow(long id) {
      this.id = id;
    }
  }

  @Test
  public void testParse() {

    Assertions.assertEquals("foo", DtoQueryRequest.parseColumn("foo"));
    assertEquals("bar", DtoQueryRequest.parseColumn("zx__t0_bar"));
    assertEquals("BAR", DtoQueryRequest.parseColumn("ZX__T0_BAR"));
    assertEquals("baz", DtoQueryRequest.parseColumn("zx__t42_baz"));
    assertEquals("BAZ", DtoQueryRequest.parseColumn("ZX__T42_BAZ"));

    assertEquals("e_t42_nope", DtoQueryRequest.parseColumn("e_t42_nope"));
    assertEquals("_f_t42_nope", DtoQueryRequest.parseColumn("_f_t42_nope"));
  }
}
