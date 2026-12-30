package org.tests.model.array;

import java.util.Objects;
import java.util.UUID;

public final class ArrayUuidId {

  private final UUID value;

  public ArrayUuidId(UUID value) {
    this.value = value;
  }

  public UUID value() {
    return value;
  }

  @Override
  public boolean equals(Object o) {
    return o instanceof ArrayUuidId && ((ArrayUuidId) o).value.equals(value);
  }

  @Override
  public int hashCode() {
    return Objects.hash(value);
  }
}
