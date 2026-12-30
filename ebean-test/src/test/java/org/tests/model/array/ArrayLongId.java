package org.tests.model.array;

import java.util.Objects;

public final class ArrayLongId {

  private final Long value;

  public ArrayLongId(Long value) {
    this.value = value;
  }

  public Long value() {
    return value;
  }

  @Override
  public boolean equals(Object o) {
    return o instanceof ArrayLongId && ((ArrayLongId) o).value.equals(value);
  }

  @Override
  public int hashCode() {
    return Objects.hash(value);
  }
}
