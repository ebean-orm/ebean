package org.tests.model.array;

import io.ebean.DB;
import io.ebean.Query;
import io.ebean.annotation.Platform;
import io.ebean.xtest.BaseTestCase;
import io.ebean.xtest.IgnorePlatform;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * DbArray with elements mapped by a ScalarTypeConverter or AttributeConverter.
 */
class TestDbArray_customType extends BaseTestCase {

  private final ArrayUuidId uuid0 = new ArrayUuidId(UUID.randomUUID());
  private final ArrayUuidId uuid1 = new ArrayUuidId(UUID.randomUUID());
  private final ArrayLongId long0 = new ArrayLongId(95L);
  private final ArrayLongId long1 = new ArrayLongId(96L);
  private final ArrayCode code0 = new ArrayCode("a");
  private final ArrayCode code1 = new ArrayCode("b");

  @Test
  @IgnorePlatform(Platform.HANA)
  void insertUpdateFind() {
    EArrayCustomBean bean = insert();

    EArrayCustomBean found = DB.find(EArrayCustomBean.class, bean.id);
    assertThat(found.uuidIds).containsExactly(uuid1, uuid0, uuid1);
    assertThat(found.longIds).containsExactlyInAnyOrder(long0, long1);
    assertThat(found.codes).containsExactly(code1, code0);

    found.uuidIds.remove(uuid0);
    found.longIds.remove(long0);
    found.codes.remove(code1);
    DB.save(found);

    EArrayCustomBean updated = DB.find(EArrayCustomBean.class, bean.id);
    assertThat(updated.uuidIds).containsExactly(uuid1, uuid1);
    assertThat(updated.longIds).containsExactly(long1);
    assertThat(updated.codes).containsExactly(code0);
  }

  @Test
  @IgnorePlatform(Platform.HANA)
  void json() {
    EArrayCustomBean bean = insert();

    String json = DB.json().toJson(bean);
    assertThat(json).contains("\"longIds\":[95,96]").contains("\"" + uuid0.value() + "\"").contains("\"codes\":[\"b\",\"a\"]");

    EArrayCustomBean parsed = DB.json().toBean(EArrayCustomBean.class, json);
    assertThat(parsed.uuidIds).isEqualTo(bean.uuidIds);
    assertThat(parsed.longIds).isEqualTo(bean.longIds);
    assertThat(parsed.codes).isEqualTo(bean.codes);
  }

  @Test
  void arrayContains() {
    if (!isPostgresCompatible()) {
      return;
    }
    EArrayCustomBean bean = insert();
    insert(new ArrayUuidId(UUID.randomUUID()));

    Query<EArrayCustomBean> query = DB.find(EArrayCustomBean.class)
      .where()
      .arrayContains("uuidIds", uuid0, uuid1)
      .arrayContains("longIds", long1)
      .arrayContains("codes", code0)
      .query();

    assertThat(query.findIds()).isEqualTo(List.of(bean.id));
  }

  private EArrayCustomBean insert() {
    return insert(uuid1, uuid0, uuid1);
  }

  private EArrayCustomBean insert(ArrayUuidId... uuids) {
    EArrayCustomBean bean = new EArrayCustomBean();
    bean.uuidIds.addAll(List.of(uuids));
    bean.longIds.add(long0);
    bean.longIds.add(long1);
    bean.codes.add(code1);
    bean.codes.add(code0);
    DB.save(bean);
    return bean;
  }
}
