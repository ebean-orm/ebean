package org.tests.basic;

import io.ebean.DB;
import io.ebean.InTuples;
import io.ebean.Pairs;
import io.ebean.annotation.Platform;
import io.ebean.test.LoggedSql;
import io.ebean.xtest.BaseTestCase;
import io.ebean.xtest.ForPlatform;
import io.ebeaninternal.api.SpiQuery;
import io.ebeaninternal.server.expression.DefaultExpressionRequest;
import jakarta.persistence.OptimisticLockException;
import org.junit.jupiter.api.Test;
import org.tests.model.basic.EBasicSensitive;
import org.tests.model.basic.EBasicSensitiveAddress;
import org.tests.model.basic.EBasicSensitiveCard;
import org.tests.model.basic.Order;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TestSensitiveBindLog extends BaseTestCase {

  @Test
  void insertUpdate_bindLogMasksSensitiveValues() {
    EBasicSensitive bean = newBean("TX-insert");

    LoggedSql.start();
    DB.save(bean);
    bean.setTaxNumber("TX-update");
    bean.setProfile(Map.of("ssn", "987-65-4321"));
    DB.save(bean);
    List<String> sql = LoggedSql.stop();

    assertThat(sql).hasSize(2);
    assertThat(sql.get(0)).contains("; -- bind(visible-name,taxNumber=T*******t,dob=****,balance=****,riskFlags=****,profile=****,phoneNumbers=****,1,VISA,cardNumber=4**************1,street=1***********t,city=S*********d)");
    assertThat(sql.get(1)).contains("; -- bind(taxNumber=T*******e,profile=****,phoneNumbers=****,2," + bean.getId() + ",1)");

    DB.delete(bean);
  }

  @Test
  void batchInsert_bindLogMasksSensitiveValues() {
    EBasicSensitive first = newBean("TX-batch-1");
    EBasicSensitive second = newBean("TX-batch-2");

    LoggedSql.start();
    DB.saveAll(List.of(first, second));
    List<String> sql = LoggedSql.stop();

    assertThat(sql).hasSize(4);
    assertThat(sql.get(0)).contains("insert into e_basic_sensitive");
    assertThat(sql.get(1)).contains(" -- bind(visible-name,taxNumber=T********1,dob=****,balance=****,riskFlags=****,profile=****,phoneNumbers=****,1,VISA,cardNumber=4**************1,street=1***********t,city=S*********d)");
    assertThat(sql.get(2)).contains(" -- bind(visible-name,taxNumber=T********2,dob=****,balance=****,riskFlags=****,profile=****,phoneNumbers=****,1,VISA,cardNumber=4**************1,street=1***********t,city=S*********d)");
    assertThat(sql.get(3)).contains("executeBatch() size:2");

    DB.deleteAll(List.of(first, second));
  }

  @Test
  void optimisticLock_messageMasksSensitiveValues() {
    EBasicSensitive bean = newBean("TX-lock");
    DB.save(bean);
    EBasicSensitive stale = DB.find(EBasicSensitive.class, bean.getId());
    bean.setTaxNumber("TX-lock-first");
    DB.save(bean);

    stale.setTaxNumber("TX-lock-second");
    LoggedSql.start();
    try {
      assertThatThrownBy(() -> DB.save(stale))
        .isInstanceOf(OptimisticLockException.class)
        .hasMessageContaining("bind[taxNumber=T************d,2," + bean.getId() + ",1]")
        .hasMessageNotContaining("TX-lock-second");
    } finally {
      LoggedSql.stop();
    }

    DB.delete(bean);
  }

  @Test
  void query_bindLogMasksSensitiveValues() {
    LoggedSql.start();
    DB.find(EBasicSensitive.class).where().eq("name", "visible-name").eq("taxNumber", "TX-query").findList();
    DB.find(EBasicSensitive.class).where().in("taxNumber", "TX-query", "TX-other").findList();
    DB.find(EBasicSensitive.class).where().startsWith("taxNumber", "TX-q").findList();
    DB.find(EBasicSensitive.class).where().between("balance", 1000d, 2000d).findList();
    DB.find(EBasicSensitive.class).where().ieq("card.cardNumber", "4111111111111111").findList();
    DB.find(EBasicSensitive.class).where().inRange("dob", LocalDate.of(1990, 1, 1), LocalDate.of(1991, 1, 1)).findList();
    DB.find(EBasicSensitive.class).where().allEq(Map.of("taxNumber", "TX-query")).findList();
    DB.find(EBasicSensitive.class).where().betweenProperties("dob", "dob", LocalDate.of(1990, 1, 2)).findList();
    DB.createQuery(EBasicSensitive.class, "where taxNumber = :tax").setParameter("tax", "TX-query").findList();
    DB.find(EBasicSensitive.class).where().eq("address.city", "Springfield").findList();
    DB.find(EBasicSensitive.class).where().endsWith("taxNumber", "6789").findList();
    DB.find(EBasicSensitive.class).where().icontains("taxNumber", "TX-Query").findList();
    DB.find(EBasicSensitive.class).where().like("taxNumber", "%6789").findList();
    List<String> sql = LoggedSql.stop();

    assertThat(sql).hasSize(13);
    assertThat(sql.get(0)).contains("; --bind(visible-name,T******y)");
    assertThat(sql.get(1)).contains("; --bind(Array[2]={T******y,T******r})");
    assertThat(sql.get(2)).contains("; --bind(T**q%)");
    assertThat(sql.get(3)).contains("; --bind(****,****)");
    assertThat(sql.get(4)).contains("; --bind(4**************1)");
    assertThat(sql.get(5)).contains("; --bind(****,****)");
    assertThat(sql.get(6)).contains("; --bind(T******y)");
    assertThat(sql.get(7)).contains("; --bind(****)");
    assertThat(sql.get(8)).contains("; --bind(T******y)");
    assertThat(sql.get(9)).contains("; --bind(S*********d)");
    assertThat(sql.get(10)).contains("; --bind(%6**9)");
    assertThat(sql.get(11)).contains("; --bind(%t******y%)");
    assertThat(sql.get(12)).contains("; --bind(****)");
  }

  @Test
  @ForPlatform(Platform.H2)
  void queryTuplesPairsBitwise_bindLogMasksSensitiveValues() {
    LoggedSql.start();
    DB.find(EBasicSensitive.class).where().inTuples(InTuples.of("name", "taxNumber").add("visible-name", "TX-query")).findList();
    DB.find(EBasicSensitive.class).where().inPairs(new Pairs("name", "taxNumber").add("visible-name", "TX-query")).findList();
    DB.find(EBasicSensitive.class).where().bitwiseAny("riskFlags", 4).findList();
    DB.find(EBasicSensitive.class).where().inPairs(new Pairs("name", "taxNumber").add("x", "123")).findList();
    List<String> sql = LoggedSql.stop();

    assertThat(sql).hasSize(4);
    assertThat(sql.get(0)).contains("; --bind(visible-name,T******y)");
    assertThat(sql.get(1)).contains("; --bind(Array[1]={visible-name-T******y})");
    assertThat(sql.get(2)).contains("; --bind(****,****)");
    assertThat(sql.get(3)).contains("; --bind(Array[1]={x-***})");
  }

  @Test
  void subQuery_bindLogMasksSensitiveValues() {
    LoggedSql.start();
    DB.find(EBasicSensitive.class).where()
      .in("id", DB.find(EBasicSensitive.class).select("id").where().eq("taxNumber", "TX-sub").query())
      .findList();
    DB.find(EBasicSensitive.class).where()
      .exists(DB.find(EBasicSensitive.class).where().eq("name", "visible-name").eq("taxNumber", "TX-sub").query())
      .findList();
    DB.find(EBasicSensitive.class).where()
      .in("id", DB.find(EBasicSensitive.class).select("id").where().endsWith("taxNumber", "6789").query())
      .findList();
    List<String> sql = LoggedSql.stop();

    assertThat(sql).hasSize(3);
    assertThat(sql.get(0)).contains("; --bind(T****b)");
    assertThat(sql.get(1)).contains("; --bind(visible-name,T****b)");
    assertThat(sql.get(2)).contains("; --bind(%6**9)");
  }

  @Test
  void jsonAndArrayExpressions_bindLogMasksSensitiveValues() {
    // H2 has no SQL for these expressions, so collect their bind values directly
    SpiQuery<EBasicSensitive> query = (SpiQuery<EBasicSensitive>) DB.find(EBasicSensitive.class).where()
      .jsonEqualTo("profile", "ssn", "123-45-6789")
      .jsonBetween("profile", "score", 1, 9)
      .arrayContains("phoneNumbers", "+1-555-0100", "+1-555-0101")
      .query();

    DefaultExpressionRequest request = new DefaultExpressionRequest(getBeanDescriptor(EBasicSensitive.class));
    query.whereExpressions().addBindValues(request);

    assertThat(request.bindLog()).isEqualTo("1*********9,****,****,+*********0,+*********1");
    assertThat(request.bindValues()).containsExactly("123-45-6789", 1, 9, "+1-555-0100", "+1-555-0101");
  }

  @Test
  void updateQuerySet_acceptsPathThatIsNotAProperty() {
    assertThatNoException().isThrownBy(() -> DB.find(Order.class).asUpdate().set("customer.some_db_column", "x"));
  }

  @Test
  @ForPlatform(Platform.H2)
  void emptyTuplesAndPairs_acceptPathThatIsNotAProperty() {
    assertThat(DB.find(Order.class).where().inTuples(InTuples.of("id", "customer.some_db_column")).findList()).isEmpty();
    assertThat(DB.find(Order.class).where().inPairs(new Pairs("status", "customer.some_db_column")).findList()).isEmpty();
  }

  @Test
  void updateQuery_bindLogMasksSensitiveValues() {
    EBasicSensitive bean = newBean("TX-update-query");
    DB.save(bean);

    LoggedSql.start();
    int rows = DB.find(EBasicSensitive.class).asUpdate()
      .set("taxNumber", "TX-update-query-2")
      .set("name", "visible-updated")
      .where().eq("taxNumber", "TX-update-query")
      .update();
    List<String> sql = LoggedSql.stop();

    assertThat(rows).isEqualTo(1);
    assertThat(sql).hasSize(1);
    assertThat(sql.get(0)).contains("--bind(T***************2,visible-updated,T*************y)");
    assertThat(DB.find(EBasicSensitive.class, bean.getId()).getTaxNumber()).isEqualTo("TX-update-query-2");

    DB.delete(DB.find(EBasicSensitive.class, bean.getId()));
  }

  @Test
  void updateQueryEmbeddedPath_bindLogMasksSensitiveValues() {
    EBasicSensitive bean = newBean("TX-update-embedded");
    DB.save(bean);

    LoggedSql.start();
    int rows = DB.find(EBasicSensitive.class).asUpdate()
      .set("card.cardNumber", "5500000000000004")
      .set("card.brand", "MASTERCARD")
      .where().idEq(bean.getId())
      .update();
    List<String> sql = LoggedSql.stop();

    assertThat(rows).isEqualTo(1);
    assertThat(sql).hasSize(1);
    assertThat(sql.get(0)).contains("--bind(5**************4,MASTERCARD," + bean.getId()).doesNotContain("5500000000000004");
    assertThat(DB.find(EBasicSensitive.class, bean.getId()).getCard().getCardNumber()).isEqualTo("5500000000000004");

    DB.delete(DB.find(EBasicSensitive.class, bean.getId()));
  }

  @Test
  void roundTrip_bindsAndReadsRealValues() {
    EBasicSensitive bean = newBean("TX-round-trip");
    DB.save(bean);

    EBasicSensitive found = DB.find(EBasicSensitive.class, bean.getId());
    assertThat(found.getName()).isEqualTo("visible-name");
    assertThat(found.getTaxNumber()).isEqualTo("TX-round-trip");
    assertThat(found.getDob()).isEqualTo(LocalDate.of(1990, 1, 2));
    assertThat(found.getBalance()).isEqualTo(1234.5);
    assertThat(found.getRiskFlags()).isEqualTo(5L);
    assertThat(found.getProfile()).isEqualTo(Map.of("ssn", "123-45-6789"));
    assertThat(found.getPhoneNumbers()).containsExactly("+1-555-0100");
    assertThat(found.getCard().getBrand()).isEqualTo("VISA");
    assertThat(found.getCard().getCardNumber()).isEqualTo("4111111111111111");
    assertThat(found.getAddress().getStreet()).isEqualTo("1 Main Street");
    assertThat(found.getAddress().getCity()).isEqualTo("Springfield");

    EBasicSensitive byQuery = DB.find(EBasicSensitive.class).where()
      .eq("taxNumber", "TX-round-trip")
      .in("dob", LocalDate.of(1990, 1, 2))
      .between("balance", 1000d, 2000d)
      .startsWith("card.cardNumber", "4111")
      .findOne();
    assertThat(byQuery).isNotNull();
    assertThat(byQuery.getId()).isEqualTo(bean.getId());

    DB.delete(found);
  }

  private static EBasicSensitive newBean(String taxNumber) {
    EBasicSensitiveCard card = new EBasicSensitiveCard();
    card.setBrand("VISA");
    card.setCardNumber("4111111111111111");

    EBasicSensitiveAddress address = new EBasicSensitiveAddress();
    address.setStreet("1 Main Street");
    address.setCity("Springfield");

    EBasicSensitive bean = new EBasicSensitive();
    bean.setName("visible-name");
    bean.setTaxNumber(taxNumber);
    bean.setDob(LocalDate.of(1990, 1, 2));
    bean.setBalance(1234.5);
    bean.setRiskFlags(5L);
    bean.setProfile(Map.of("ssn", "123-45-6789"));
    bean.setPhoneNumbers(List.of("+1-555-0100"));
    bean.setCard(card);
    bean.setAddress(address);
    return bean;
  }
}
