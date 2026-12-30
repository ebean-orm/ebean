package io.ebeaninternal.server.type;

import io.avaje.json.JsonReader;
import io.avaje.json.JsonWriter;
import io.avaje.json.stream.JsonStream;
import io.ebean.config.ScalarTypeConverter;
import io.ebean.core.type.ScalarType;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringWriter;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Array types with elements mapped by a custom ScalarType.
 */
@SuppressWarnings({"rawtypes", "unchecked"})
class PlatformArrayTypeForScalarTest extends BasePlatformArrayTypeFactoryTest {

  static final ScalarType<?> UUID_ID = wrap(new ScalarTypeUUIDNative());
  static final ScalarType<?> LONG_ID = wrap(new ScalarTypeLong());
  static final ScalarType<?> STRING_ID = wrap(ScalarTypeString.INSTANCE);

  static List<PlatformArrayTypeFactory> listFactories() {
    return List.of(ScalarTypeArrayList.factory(), ScalarTypeArrayListH2.factory(), new PlatformArrayTypeJsonList());
  }

  static List<PlatformArrayTypeFactory> setFactories() {
    return List.of(ScalarTypeArraySet.factory(), ScalarTypeArraySetH2.factory(), new PlatformArrayTypeJsonSet());
  }

  @Test
  void list_formatParse() throws IOException {
    UUID uuid = UUID.randomUUID();
    for (PlatformArrayTypeFactory factory : listFactories()) {
      assertRoundTrip(factory, UUID_ID, List.of(new Id(uuid)), "[\"" + uuid + "\"]");
      assertRoundTrip(factory, LONG_ID, List.of(new Id(2L), new Id(1L), new Id(2L)), "[2,1,2]");
      assertRoundTrip(factory, STRING_ID, List.of(new Id("b"), new Id("a")), "[\"b\",\"a\"]");
    }
  }

  @Test
  void set_formatParse() throws IOException {
    UUID uuid = UUID.randomUUID();
    for (PlatformArrayTypeFactory factory : setFactories()) {
      assertRoundTrip(factory, UUID_ID, setOf(new Id(uuid)), "[\"" + uuid + "\"]");
      assertRoundTrip(factory, LONG_ID, setOf(new Id(2L), new Id(1L)), "[2,1]");
      assertRoundTrip(factory, STRING_ID, setOf(new Id("b"), new Id("a")), "[\"b\",\"a\"]");
    }
  }

  @Test
  void columnDefinition() {
    for (PlatformArrayTypeFactory factory : List.of(ScalarTypeArrayList.factory(), ScalarTypeArraySet.factory(),
      ScalarTypeArrayListH2.factory(), ScalarTypeArraySetH2.factory())) {
      assertThat(arrayType(factory, UUID_ID).getDbColumnDefn()).isEqualTo("uuid[]");
      assertThat(arrayType(factory, LONG_ID).getDbColumnDefn()).isEqualTo("bigint[]");
      assertThat(arrayType(factory, STRING_ID).getDbColumnDefn()).isEqualTo("varchar[]");
      assertThat(arrayType(factory, UUID_ID).elementType()).isEqualTo(Id.class);
    }
  }

  @Test
  void bindNull() throws Exception {
    for (PlatformArrayTypeFactory factory : List.of(ScalarTypeArrayList.factory(), ScalarTypeArraySet.factory())) {
      assertBindNullTo_Null(factory.typeForScalar(UUID_ID, true));
      assertBindNullTo_EmptyArray(factory.typeForScalar(UUID_ID, false));
    }
  }

  @Test
  void unsupportedJdbcType() {
    ScalarType<?> booleanId = wrap(new ScalarTypeBoolean.Native());
    assertThatThrownBy(() -> ScalarTypeArrayList.factory().typeForScalar(booleanId, true))
      .isInstanceOf(IllegalArgumentException.class)
      .hasMessageContaining("not supported for @DbArray");
  }

  private static ScalarTypeArray arrayType(PlatformArrayTypeFactory factory, ScalarType<?> element) {
    return (ScalarTypeArray) factory.typeForScalar(element, true);
  }

  private static void assertRoundTrip(PlatformArrayTypeFactory factory, ScalarType<?> element, Collection<Id> input, String json) throws IOException {
    ScalarType type = factory.typeForScalar(element, true);
    assertThat(type.format(input)).isEqualTo(json);
    assertThat(type.parse(json)).isEqualTo(input);

    StringWriter out = new StringWriter();
    try (JsonWriter writer = JsonStream.builder().build().writer(out)) {
      type.jsonWrite(writer, input);
    }
    assertThat(out.toString()).isEqualTo(json);

    try (JsonReader parser = JsonStream.builder().build().reader(json)) {
      assertThat(type.jsonRead(parser)).isEqualTo(input);
    }
  }

  private static LinkedHashSet<Id> setOf(Id... ids) {
    return new LinkedHashSet<>(Arrays.asList(ids));
  }

  private static <S> ScalarType<Id> wrap(ScalarType<S> scalarType) {
    return new ScalarTypeWrapper<>(Id.class, scalarType, new ScalarTypeConverter<Id, S>() {
      @Override
      public Id getNullValue() {
        return null;
      }

      @Override
      public Id wrapValue(S value) {
        return value == null ? null : new Id(value);
      }

      @Override
      public S unwrapValue(Id id) {
        return id == null ? null : (S) id.value;
      }
    });
  }

  static final class Id {
    final Object value;

    Id(Object value) {
      this.value = value;
    }

    @Override
    public boolean equals(Object o) {
      return o instanceof Id && ((Id) o).value.equals(value);
    }

    @Override
    public int hashCode() {
      return Objects.hash(value);
    }
  }
}
