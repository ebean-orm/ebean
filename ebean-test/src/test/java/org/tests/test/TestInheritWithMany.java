package org.tests.test;

import io.ebean.xtest.BaseTestCase;
import io.ebean.DB;
import io.ebean.Database;
import io.ebeaninternal.api.SpiEbeanServer;
import io.ebeaninternal.server.deploy.BeanDescriptor;
import io.ebeaninternal.server.deploy.InheritInfo;
import org.junit.jupiter.api.Test;
import org.tests.model.inheritmany.IMRelated;
import org.tests.model.inheritmany.IMRoot;
import org.tests.model.inheritmany.IMRootOne;
import org.tests.model.inheritmany.IMRootTwo;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertNotNull;


public class TestInheritWithMany extends BaseTestCase {


  @Test
  public void test() {

    Database server = DB.getDefault();
    assertNotNull(server);

    SpiEbeanServer spiServer = (SpiEbeanServer) server;
    BeanDescriptor<IMRoot> beanDescriptor = spiServer.descriptor(IMRoot.class);
    InheritInfo inheritInfo = beanDescriptor.inheritInfo();
    assertNotNull(inheritInfo);


    IMRootOne one = new IMRootOne();
    one.setName("One Name");
    server.save(one);
    add(one, "aaa");
    add(one, "bbb");


    IMRootTwo two = new IMRootTwo();
    two.setTitle("Two Title");
    server.save(two);
    add(two, "ccc");
    add(two, "ddd");


    List<IMRoot> list = server.find(IMRoot.class).select("id").findList();

    for (IMRoot imRoot : list) {
      // lazy load the related OneToMany which is related to a non-leaf
      List<IMRelated> related = imRoot.getRelated();
      for (IMRelated imRelated : related) {
        imRelated.getName();
      }
    }

  }

  /**
   * Parents of mixed subtypes share one lazy load buffer for the path "owner.related".
   * With batch size 10 both parents are in the same batch; with batch size 1 the second
   * parent is loaded via a buffer whose property came from the first parent's subtype.
   */
  @Test
  void lazyLoadMany_whenParentsAreMixedSubtypes_sameBatch() {
    lazyLoadManyMixedSubtypes(10);
  }

  @Test
  void lazyLoadMany_whenParentsAreMixedSubtypes_separateBatches() {
    lazyLoadManyMixedSubtypes(1);
  }

  private void lazyLoadManyMixedSubtypes(int batchSize) {
    IMRootOne one = new IMRootOne();
    one.setName("mixed one");
    DB.save(one);
    add(one, "one-a");
    add(one, "one-b");

    IMRootTwo two = new IMRootTwo();
    two.setTitle("mixed two");
    DB.save(two);
    add(two, "two-a");
    add(two, "two-b");

    List<IMRelated> related = DB.find(IMRelated.class)
      .fetch("owner")
      .setLazyLoadBatchSize(batchSize)
      .where().in("owner.id", one.getId(), two.getId())
      .orderBy("id")
      .findList();

    assertThat(related).hasSize(4);
    assertThat(related.get(0).getOwner()).isInstanceOf(IMRootOne.class);
    assertThat(related.get(0).getOwner().getRelated())
      .extracting(IMRelated::getName).containsExactlyInAnyOrder("one-a", "one-b");
    assertThat(related.get(2).getOwner()).isInstanceOf(IMRootTwo.class);
    assertThat(related.get(2).getOwner().getRelated())
      .extracting(IMRelated::getName).containsExactlyInAnyOrder("two-a", "two-b");
  }

  private void add(IMRoot owner, String string) {

    IMRelated relate = new IMRelated();
    relate.setName(string);
    relate.setOwner(owner);

    Database server = DB.getDefault();
    server.save(relate);
  }


}
