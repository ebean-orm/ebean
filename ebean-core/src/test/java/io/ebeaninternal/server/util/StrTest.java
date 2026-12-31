package io.ebeaninternal.server.util;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class StrTest {

  @Test
  void maskSensitive_showsFirstAndLastCharacter() {
    assertThat(Str.maskSensitive("abcde")).isEqualTo("a***e");
    assertThat(Str.maskSensitive("123-45-6789")).isEqualTo("1*********9");
  }

  @Test
  void maskSensitive_shortValueIsAsterisksOnly() {
    assertThat(Str.maskSensitive("")).isEqualTo("");
    assertThat(Str.maskSensitive("a")).isEqualTo("*");
    assertThat(Str.maskSensitive("ab")).isEqualTo("**");
    assertThat(Str.maskSensitive("123")).isEqualTo("***");
    assertThat(Str.maskSensitive("1234")).isEqualTo("****");
  }

  @Test
  void maskSensitive_null() {
    assertThat(Str.maskSensitive(null)).isEqualTo("null");
  }

  @Test
  void maskSensitive_valueThatIsNotTextIsFullyMasked() {
    assertThat(Str.maskSensitive(LocalDate.of(1990, 1, 2))).isEqualTo("****");
    assertThat(Str.maskSensitive(new BigDecimal("1234.50"))).isEqualTo("****");
    assertThat(Str.maskSensitive(7L)).isEqualTo("****");
    assertThat(Str.maskSensitive(Boolean.TRUE)).isEqualTo("****");
    assertThat(Str.maskSensitive(Boolean.FALSE)).isEqualTo("****");
    assertThat(Str.maskSensitive(DayOfWeek.MONDAY)).isEqualTo("****");
    assertThat(Str.maskSensitive(Map.of("ssn", "123-45-6789"))).isEqualTo("****");
    assertThat(Str.maskSensitive(List.of("+1-555-0100"))).isEqualTo("****");
  }

  @Test
  void maskSensitive_charSequence() {
    assertThat(Str.maskSensitive(new StringBuilder("abcde"))).isEqualTo("a***e");
  }

  @Test
  void maskSensitive_countsCodePoints() {
    String scriptA = "\uD835\uDC9C";
    assertThat(Str.maskSensitive(scriptA + "bcd" + scriptA)).isEqualTo(scriptA + "***" + scriptA);
    assertThat(Str.maskSensitive(scriptA + "bc" + scriptA)).isEqualTo("****");
    assertThat(Str.maskSensitive(scriptA + scriptA)).isEqualTo("**");
  }
}
