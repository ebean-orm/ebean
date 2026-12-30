package io.ebeaninternal.server.type;

import io.ebean.DatabaseBuilder;
import io.ebean.config.DatabaseConfig;
import io.ebean.config.ScalarTypeConverter;
import io.ebean.platform.postgres.PostgresPlatform;
import io.ebean.core.type.ScalarType;
import io.ebeaninternal.server.core.bootup.BootupClasses;
import org.junit.jupiter.api.Test;
import org.tests.model.basic.Car;
import org.tests.model.basic.IntEnum;
import org.tests.model.basic.VarcharEnum;

import jakarta.persistence.EnumType;
import java.lang.reflect.Type;
import java.net.URI;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Month;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class DefaultTypeManagerTest {

  private DefaultTypeManager create() {
    return create(new BootupClasses());
  }

  private DefaultTypeManager create(BootupClasses bootupClasses) {
    var serverConfig = new DatabaseConfig();
    serverConfig.setDatabasePlatform(new PostgresPlatform());
    return new DefaultTypeManager(serverConfig, bootupClasses);
  }

  @Test
  public void isIntegerType() {
    DefaultTypeManager typeManager = create();

    assertTrue(typeManager.isIntegerType("1"));
    assertTrue(typeManager.isIntegerType("0"));

    assertFalse(typeManager.isIntegerType("A"));
    assertFalse(typeManager.isIntegerType("01"));
    assertFalse(typeManager.isIntegerType(" 01"));
    assertFalse(typeManager.isIntegerType(" 0"));
    assertFalse(typeManager.isIntegerType(" 1"));
    assertFalse(typeManager.isIntegerType(" A"));
  }


  @Test
  public void enumDayMonth_builtIn_overrideAsString() {
    DefaultTypeManager typeManager = create();

    ScalarType<?> type = typeManager.enumType(Month.class, null);
    assertThat(type).isInstanceOf(ScalarTypeEnumWithMapping.class).as("built in type");

    // mapped explicitly as JPA EnumType.STRING
    type = typeManager.enumType(Month.class, EnumType.STRING);
    assertThat(type).isInstanceOf(ScalarTypeEnumStandard.StringEnum.class).as("override built in type");
    try {
      typeManager.enumType(Month.class, EnumType.ORDINAL);
      assertThat(true).isFalse().as("never get here");

    } catch (IllegalStateException e) {
      assertThat(e.getMessage()).contains("It is mapped using 2 of (ORDINAL, STRING or an Ebean mapping) when only one is supported.");
    }
  }

  @Test
  public void enumMonth_builtIn_overrideAsOrdinal() {
    DefaultTypeManager typeManager = create();

    // mapped explicitly as JPA EnumType.STRING
    ScalarType<?> type = typeManager.enumType(Month.class, EnumType.ORDINAL);
    assertThat(type).isInstanceOf(ScalarTypeEnumStandard.OrdinalEnum.class).as("override built in type");
    try {
      typeManager.enumType(Month.class, EnumType.STRING);
      assertThat(true).isFalse().as("never get here");
    } catch (IllegalStateException e) {
      assertThat(e.getMessage()).contains("It is mapped using 2 of (ORDINAL, STRING or an Ebean mapping) when only one is supported.");
    }
  }

  @Test
  public void enumDayOfWeek_builtIn_overrideAsString() {
    DefaultTypeManager typeManager = create();

    ScalarType<?> type = typeManager.enumType(DayOfWeek.class, null);
    assertThat(type).isInstanceOf(ScalarTypeEnumWithMapping.class).as("built in type");

    // mapped explicitly as JPA EnumType.STRING
    type = typeManager.enumType(DayOfWeek.class, EnumType.STRING);
    assertThat(type).isInstanceOf(ScalarTypeEnumStandard.StringEnum.class).as("override built in type");
    try {
      typeManager.enumType(DayOfWeek.class, EnumType.ORDINAL);
      assertThat(true).isFalse().as("never get here");
    } catch (IllegalStateException e) {
      assertThat(e.getMessage()).contains("It is mapped using 2 of (ORDINAL, STRING or an Ebean mapping) when only one is supported.");
    }
  }

  @Test
  public void enumDayOfWeek_builtIn_overrideAsOrdinal() {
    DefaultTypeManager typeManager = create();

    // mapped explicitly as JPA EnumType.STRING
    ScalarType<?> type = typeManager.enumType(DayOfWeek.class, EnumType.ORDINAL);
    assertThat(type).isInstanceOf(ScalarTypeEnumStandard.OrdinalEnum.class).as("override built in type");
    try {
      typeManager.enumType(DayOfWeek.class, EnumType.STRING);
      assertThat(true).isFalse().as("never get here");
    } catch (IllegalStateException e) {
      assertThat(e.getMessage()).contains("It is mapped using 2 of (ORDINAL, STRING or an Ebean mapping) when only one is supported.");
    }
  }

  @Test
  public void createEnumScalarTypePerExtentions() {
    DefaultTypeManager typeManager = create();

    ScalarType<?> type = typeManager.enumType(VarcharEnum.class, EnumType.ORDINAL);
    assertThat(type).isInstanceOf(ScalarTypeEnumWithMapping.class);
    // withConstraint false
    assertThat(((ScalarTypeEnumWithMapping) type).getDbCheckConstraintValues()).isNull();

    type = typeManager.enumType(IntEnum.class, EnumType.ORDINAL);
    assertThat(type).isInstanceOf(ScalarTypeEnumWithMapping.class);
    ScalarTypeEnumWithMapping enumWithMapping = (ScalarTypeEnumWithMapping) type;
    // withConstraint true
    assertThat(enumWithMapping.getDbCheckConstraintValues()).hasSize(3);
    assertThat(enumWithMapping.getDbCheckConstraintValues()).contains("100", "101", "102");

    type = typeManager.enumType(Car.Size.class, EnumType.ORDINAL);
    assertThat(type).isInstanceOf(ScalarTypeEnumWithMapping.class);
    enumWithMapping = (ScalarTypeEnumWithMapping) type;
    // withConstraint true
    assertThat(enumWithMapping.getDbCheckConstraintValues()).hasSize(2);
    assertThat(enumWithMapping.getDbCheckConstraintValues()).contains("'L'", "'S'");
  }

  @Test
  void dbArray_builtInTypes() throws Exception {
    DefaultTypeManager typeManager = create();

    assertThat(arrayColumn(typeManager, "dates")).isEqualTo("date[]");
    assertThatThrownBy(() -> arrayColumn(typeManager, "uris"))
      .isInstanceOf(IllegalArgumentException.class)
      .hasMessageContaining("not supported for @DbArray mapping");
  }

  @Test
  void dbArray_converterForBuiltInType_isUsed() throws Exception {
    DefaultTypeManager typeManager = create(new BootupClasses(Set.of(LocalDateAsInteger.class, UriAsString.class)));

    assertThat(arrayColumn(typeManager, "dates")).isEqualTo("integer[]");
    assertThat(arrayColumn(typeManager, "uris")).isEqualTo("varchar[]");
  }

  private static String arrayColumn(DefaultTypeManager typeManager, String field) throws NoSuchFieldException {
    Type genericType = ArrayFields.class.getDeclaredField(field).getGenericType();
    return ((ScalarTypeArray) typeManager.dbArrayType(List.class, genericType, true)).getDbColumnDefn();
  }

  static class ArrayFields {
    List<LocalDate> dates;
    List<URI> uris;
  }

  public static class LocalDateAsInteger implements ScalarTypeConverter<LocalDate, Integer> {

    @Override
    public LocalDate getNullValue() {
      return null;
    }

    @Override
    public LocalDate wrapValue(Integer value) {
      return LocalDate.ofEpochDay(value);
    }

    @Override
    public Integer unwrapValue(LocalDate date) {
      return (int) date.toEpochDay();
    }
  }

  public static class UriAsString implements ScalarTypeConverter<URI, String> {

    @Override
    public URI getNullValue() {
      return null;
    }

    @Override
    public URI wrapValue(String value) {
      return URI.create(value);
    }

    @Override
    public String unwrapValue(URI uri) {
      return uri.toString();
    }
  }
}
