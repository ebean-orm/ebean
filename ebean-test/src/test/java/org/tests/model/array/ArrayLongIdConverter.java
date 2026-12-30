package org.tests.model.array;

import io.ebean.config.ScalarTypeConverter;

public class ArrayLongIdConverter implements ScalarTypeConverter<ArrayLongId, Long> {

  @Override
  public ArrayLongId getNullValue() {
    return null;
  }

  @Override
  public ArrayLongId wrapValue(Long value) {
    return value == null ? null : new ArrayLongId(value);
  }

  @Override
  public Long unwrapValue(ArrayLongId id) {
    return id == null ? null : id.value();
  }
}
