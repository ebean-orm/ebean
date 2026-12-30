package org.tests.model.array;

import io.ebean.config.ScalarTypeConverter;

import java.util.UUID;

public class ArrayUuidIdConverter implements ScalarTypeConverter<ArrayUuidId, UUID> {

  @Override
  public ArrayUuidId getNullValue() {
    return null;
  }

  @Override
  public ArrayUuidId wrapValue(UUID value) {
    return value == null ? null : new ArrayUuidId(value);
  }

  @Override
  public UUID unwrapValue(ArrayUuidId id) {
    return id == null ? null : id.value();
  }
}
