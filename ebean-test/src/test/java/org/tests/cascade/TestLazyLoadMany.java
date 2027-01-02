package org.tests.cascade;

import io.ebean.DB;
import io.ebean.Transaction;
import io.ebean.xtest.BaseTestCase;
import org.junit.jupiter.api.Test;
import org.tests.model.basic.Customer;
import org.tests.model.basic.Order;
import org.tests.model.basic.ResetBasicData;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TestLazyLoadMany extends BaseTestCase {

  COOne create(String parentName, int childCount) {
    COOne m0 = new COOne(parentName);
    for (int i = 0; i < childCount; i++) {
      m0.getChildren().add(new COOneMany(parentName+"_"+i));
    }
    return m0;
  }

  @Test
  void loadAfterPCCleared() {

    var m0 = create("tll-m0", 2);
    var m1 = create("tll-m1", 4);
    var m2 = create("tll-m2", 5);

    DB.saveAll(m0, m1, m2);

    try (Transaction transaction = DB.beginTransaction()) {
      List<COOne> children = DB.find(COOne.class)
        .setLazyLoadBatchSize(2)
        .where().startsWith("name", "tll-m")
        .orderBy("name")
        .findList();

      assertThat(children).hasSize(3);
      assertThat(children.get(0).getChildren()).describedAs("invoke lazy loading on children").hasSize(2);

      DB.sqlUpdate("update coone set name = ? where id = ?")
        .setParameters("new name", children.get(0).getId())
        .executeNow(); // clears the persistence context in 14.0.0+ due to #3295 #3301

      // the children here were already lazy loaded
      assertThat(children.get(1).getChildren()).hasSize(4);
      // this invokes the lazy loading of children AFTER the persistence context was cleared
      assertThat(children.get(2).getChildren()).hasSize(5);

      transaction.rollback();
    } finally {
      DB.deleteAll(List.of(m0, m1, m2));
    }
  }

  @Test
  void loadHeldReferenceAndManyAfterBulkUpdateAndReRead() {
    ResetBasicData.reset();
    Order seedOrder = DB.find(Order.class).setMaxRows(1).findOne();
    assertThat(seedOrder).isNotNull();
    Integer orderId = seedOrder.getId();
    Integer customerId = seedOrder.getCustomer().getId();
    int expectedOrders = DB.find(Order.class).where().eq("customer.id", customerId).findCount();
    assertThat(expectedOrders).isGreaterThan(0);

    try (Transaction t0 = DB.beginTransaction()) {
      // 0. Held reference bean after bulk update WITHOUT re-read (evicted from context)
      Customer heldEvictedRef = DB.find(Order.class).setUseCache(false).setId(orderId).findOne().getCustomer();
      DB.update(Customer.class).set("name", "tll-updated-0").where().idEq(customerId).update();
      assertThat(heldEvictedRef.getName()).isEqualTo("tll-updated-0");
      t0.rollback();
    }

    try (Transaction transaction = DB.beginTransaction()) {
      // 1. Held reference bean not yet loaded before bulk update + re-read
      Customer heldRef = DB.find(Order.class).setUseCache(false).setId(orderId).findOne().getCustomer();
      DB.update(Customer.class).set("name", "tll-updated-1").where().idEq(customerId).update();
      Customer fresh1 = DB.find(Customer.class).setUseCache(false).setId(customerId).findOne();
      assertThat(fresh1).isNotSameAs(heldRef);

      assertThat(heldRef.getName()).isEqualTo("tll-updated-1");
      assertThat(DB.find(Customer.class).setUseCache(false).setId(customerId).findOne()).isSameAs(fresh1);

      // 2. Held loaded bean with unloaded @OneToMany before bulk update + re-read
      Customer heldCustomer = DB.find(Customer.class).setUseCache(false).setId(customerId).findOne();
      DB.update(Customer.class).set("name", "tll-updated-2").where().idEq(customerId).update();
      Customer fresh2 = DB.find(Customer.class).setUseCache(false).setId(customerId).findOne();
      assertThat(fresh2).isNotSameAs(heldCustomer);

      assertThat(heldCustomer.getOrders()).hasSize(expectedOrders);
      assertThat(DB.find(Customer.class).setUseCache(false).setId(customerId).findOne()).isSameAs(fresh2);

      // 3. Single-bean refreshMany while a different instance occupies the persistence context, and for the current instance
      DB.refreshMany(heldCustomer, "orders");
      assertThat(heldCustomer.getOrders()).hasSize(expectedOrders);
      assertThat(DB.find(Customer.class).setUseCache(false).setId(customerId).findOne()).isSameAs(fresh2);
      DB.refreshMany(fresh2, "orders");
      assertThat(fresh2.getOrders()).hasSize(expectedOrders);

      transaction.rollback();
    }
  }
}
