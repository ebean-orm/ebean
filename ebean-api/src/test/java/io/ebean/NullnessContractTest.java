package io.ebean;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.lang.reflect.AnnotatedParameterizedType;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class NullnessContractTest {

  @Test
  void currentTransactionCanReturnNull() throws NoSuchMethodException {
    for (var api : List.of(Database.class, DB.class, Finder.class, BeanFinder.class)) {
      assertThat(api.getMethod("currentTransaction").getAnnotatedReturnType().isAnnotationPresent(Nullable.class))
        .as("%s.currentTransaction() has a nullable return type", api.getSimpleName())
        .isTrue();
    }
    assertThat(Transaction.class.getMethod("current").getAnnotatedReturnType().isAnnotationPresent(Nullable.class)).isTrue();
  }

  @Test
  void scalarResultsCanContainSqlNull() throws NoSuchMethodException {
    for (var api : List.of(QueryBuilder.class, ExpressionList.class)) {
      for (var method : List.of("findSingleAttributeList", "findSingleAttributeSet")) {
        var result = (AnnotatedParameterizedType) api.getMethod(method).getAnnotatedReturnType();
        assertThat(result.getAnnotatedActualTypeArguments()[0].isAnnotationPresent(Nullable.class))
          .as("%s.%s() has nullable elements", api.getSimpleName(), method)
          .isTrue();
      }
    }
  }
}
