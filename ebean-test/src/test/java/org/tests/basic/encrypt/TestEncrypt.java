package org.tests.basic.encrypt;

import io.ebean.DB;
import io.ebean.SqlRow;
import io.ebean.annotation.Platform;
import io.ebean.config.dbplatform.DbEncrypt;
import io.ebean.test.LoggedSql;
import io.ebean.xtest.BaseTestCase;
import io.ebean.xtest.ForPlatform;
import io.ebean.xtest.IgnorePlatform;
import io.ebeaninternal.api.SpiEbeanServer;
import org.junit.jupiter.api.Test;
import org.tests.model.basic.EBasicEncrypt;
import org.tests.model.basic.EBasicEncryptRelate;

import java.sql.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

public class TestEncrypt extends BaseTestCase {


  @Test
  @ForPlatform({Platform.H2, Platform.SQLSERVER}) // only run this on H2 - PGCrypto not happy on CI server
  public void testQueryBind() {

    LoggedSql.start();
    DB.find(EBasicEncrypt.class)
      .where().startsWith("description", "Rob")
      .findList();

    List<String> loggedSql = LoggedSql.stop();
    assertThat(loggedSql).hasSize(1);
    assertThat(loggedSql.get(0)).contains("; --bind(****,Rob%)");
  }

  @Test
  @ForPlatform({Platform.H2, Platform.SQLSERVER}) // only run this on H2 - PGCrypto not happy on CI server
  public void testSubQueryBind() {

    LoggedSql.start();
    DB.find(EBasicEncrypt.class)
      .where().in("id", DB.find(EBasicEncrypt.class).select("id").where().startsWith("description", "Rob").query())
      .findList();

    List<String> loggedSql = LoggedSql.stop();
    assertThat(loggedSql).hasSize(1);
    assertThat(loggedSql.get(0)).contains("; --bind(****,Rob%)");
  }

  @Test
  @ForPlatform({Platform.H2, Platform.SQLSERVER}) // only run this on H2 - PGCrypto not happy on CI server
  public void testQueryJoin() {

    LoggedSql.start();

    DB.find(EBasicEncryptRelate.class)
      .where().eq("other.description", "foo")
      .findList();

    DB.find(EBasicEncryptRelate.class)
      .where().eq("other.description", "foo")
      .findCount();

    List<String> loggedSql = LoggedSql.stop();
    assertThat(loggedSql).hasSize(2);
    assertThat(loggedSql.get(0)).contains("left join e_basicenc t1 on t1.id = t0.other_id");
    assertThat(loggedSql.get(1)).contains("left join e_basicenc t1 on t1.id = t0.other_id");
  }

  @IgnorePlatform({Platform.ORACLE, Platform.DB2, Platform.COCKROACH})
  @Test
  public void asDto() {
    DB.find(EBasicEncrypt.class).delete();

    EBasicEncrypt e = new EBasicEncrypt();
    e.setName("name2");
    e.setDescription("descEncrypted2");
    e.setDob(new Date(System.currentTimeMillis() - 100000));

    DB.save(e);

    final EDto dto = DB.find(EBasicEncrypt.class)
      .select("name, description")
      .asDto(EDto.class)
      .findOne();

    assertThat(dto).isNotNull();
    assertThat(dto.getName()).isEqualTo("name2");
    assertThat(dto.getDescription()).isEqualTo("descEncrypted2");
  }

  public static class EDto {
    String name;
    String description;
    public EDto(){
    }
    public String getName() {
      return name;
    }

    public void setName(String name) {
      this.name = name;
    }

    public String getDescription() {
      return description;
    }

    public void setDescription(String description) {
      this.description = description;
    }
  }

  @Test
  @ForPlatform({Platform.H2, Platform.SQLSERVER})
  public void test() {

    DB.find(EBasicEncrypt.class).delete();

    EBasicEncrypt e = new EBasicEncrypt();
    e.setName("testname");
    e.setDescription("testdesc");
    long refTime = System.currentTimeMillis() - 100000;
    e.setDob(new Date(refTime));

    DB.save(e);

    SqlRow row = DB.sqlQuery("select * from e_basicenc where id = :id")
      .setParameter("id", e.getId())
      .findOne();

    row.getString("name");
    row.get("description");

    EBasicEncrypt e1 = DB.find(EBasicEncrypt.class, e.getId());

    e1.getDescription();

    e1.setName("testmod");
    e1.setDescription("moddesc");
    e1.setStatus(EBasicEncrypt.Status.ONE);

    DB.save(e1);

    EBasicEncrypt e2 = DB.find(EBasicEncrypt.class, e.getId());

    assertEquals("moddesc", e2.getDescription());
    assertEquals(EBasicEncrypt.Status.ONE, e2.getStatus());

    SpiEbeanServer server = (SpiEbeanServer) DB.getDefault();
    DbEncrypt dbEncrypt = server.databasePlatform().dbEncrypt();

    if (dbEncrypt == null) {
      // can not test the where clause
      System.out.println("TestEncrypt: Not testing where clause as no DbEncrypt");

    } else {

      List<EBasicEncrypt> list = DB.find(EBasicEncrypt.class).where()
        .eq("description", "moddesc").findList();

      assertEquals(1, list.size());

      list = DB.find(EBasicEncrypt.class).where()
        .in("description", "moddesc").findList();

      assertEquals(1, list.size());

      list = DB.find(EBasicEncrypt.class).where().startsWith("description", "modde").findList();

      assertEquals(1, list.size());

      // Note, we only have "date" precision (See #2878)
      list = DB.find(EBasicEncrypt.class).where().between("dob",
        new Date(refTime - 2 * 86400000), new Date(refTime - 1 * 86400000)).findList();

      assertEquals(0, list.size());

      list = DB.find(EBasicEncrypt.class).where().inRange("dob",
        new Date(refTime - 2 * 86400000), new Date(refTime - 1 * 86400000)).findList();

      assertEquals(0, list.size());

      list = DB.find(EBasicEncrypt.class).where().between("dob",
        new Date(refTime - 2 * 86400000), new Date(refTime + 1 * 86400000)).findList();

      assertEquals(1, list.size());

      list = DB.find(EBasicEncrypt.class).where().inRange("dob",
        new Date(refTime - 2 * 86400000), new Date(refTime + 1 * 86400000)).findList();

      assertEquals(1, list.size());


      //list = DB.find(EBasicEncrypt.class).where().inRange("dob", new Date(refTime), new Date(refTime+1)).findList();

      //assertEquals(1, list.size());
    }
  }

}
