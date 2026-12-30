package org.tests.model.array;

import java.util.Objects;

/**
 * String based type mapped with an AttributeConverter.
 */
public final class ArrayCode {

  private final String value;

  public ArrayCode(String value) {
    this.value = value;
  }

  public String value() {
    return value;
  }

  @Override
  public boolean equals(Object o) {
    return o instanceof ArrayCode && ((ArrayCode) o).value.equals(value);
  }

  @Override
  public int hashCode() {
    return Objects.hash(value);
  }
}
