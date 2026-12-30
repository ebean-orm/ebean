package io.ebeaninternal.server.type;

import io.avaje.json.JsonReader;
import io.avaje.json.stream.JsonStream;
import io.ebean.core.type.ScalarType;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The json fallback used for DbArray on platforms without ARRAY support.
 */
class PlatformArrayTypeJsonTest {

  private final UUID uuid = UUID.randomUUID();
  private final String json = "[\"" + uuid + "\"]";

  @Test
  void list_jsonRead_convertsElements() throws IOException {
    assertThat(jsonRead(new PlatformArrayTypeJsonList().typeFor(UUID.class, true))).isEqualTo(List.of(uuid));
  }

  @Test
  void set_jsonRead_convertsElements() throws IOException {
    assertThat(jsonRead(new PlatformArrayTypeJsonSet().typeFor(UUID.class, true))).isEqualTo(Set.of(uuid));
  }

  private Object jsonRead(ScalarType<?> type) throws IOException {
    try (JsonReader reader = JsonStream.builder().build().reader(json)) {
      return type.jsonRead(reader);
    }
  }
}
