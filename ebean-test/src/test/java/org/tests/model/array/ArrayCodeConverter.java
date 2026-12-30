package org.tests.model.array;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter
public class ArrayCodeConverter implements AttributeConverter<ArrayCode, String> {

  @Override
  public String convertToDatabaseColumn(ArrayCode code) {
    return code == null ? null : code.value();
  }

  @Override
  public ArrayCode convertToEntityAttribute(String value) {
    return value == null ? null : new ArrayCode(value);
  }
}
