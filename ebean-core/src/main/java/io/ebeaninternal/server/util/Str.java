package io.ebeaninternal.server.util;

/**
 * String utility for adding strings together.
 * <p>
 * Predicts a decent buffer size to append the strings into.
 */
public final class Str {

  /**
   * The longest sensitive value that the bind log masks completely. Showing the first and last character of a shorter
   * value would reveal most of it: a three digit card security code logged as {@code 1*3} is recovered in ten guesses.
   */
  private static final int FULL_MASK_MAX_LENGTH = 3;

  /**
   * The bind log form of a sensitive value that shows none of its characters. It is used for a value that is not text,
   * where the length and the first and last character of its string form would reveal a Boolean or an enum constant
   * and most of a number or a date, and for a raw like pattern, whose wildcards cannot be told apart from the value.
   */
  public static final String FIXED_MASK = "****";

  /**
   * Append strings together.
   */
  public static String add(String s0, String s1, String... args) {
    // determine a decent buffer size
    int len = 16 + s0.length();
    if (s1 != null) {
      len += s1.length();
    }
    for (String arg1 : args) {
      len += (arg1 == null) ? 0 : arg1.length();
    }

    // append all the strings into the buffer
    StringBuilder sb = new StringBuilder(len);
    sb.append(s0);
    if (s1 != null) {
      sb.append(s1);
    }
    for (String arg : args) {
      if (arg != null) {
        sb.append(arg);
      }
    }
    return sb.toString();
  }

  /**
   * Append two strings together.
   */
  public static String add(String s0, String s1) {
    //noinspection StringBufferReplaceableByString
    StringBuilder sb = new StringBuilder(s0.length() + s1.length() + 5);
    return sb.append(s0).append(s1).toString();
  }

  public static String add(String s0, String[] s1) {
    if (s1 == null || s1.length == 0) {
      return s0;
    }
    int len = s0.length();
    for (String s : s1) {
      if (s != null) {
        len += s.length();
      }
    }
    StringBuilder sb = new StringBuilder(len);
    sb.append(s0);
    for (String s : s1) {
      if (s != null) {
        sb.append(s);
      }
    }
    return sb.toString();
  }

  /**
   * Return the bind log form of a sensitive property value. Text shows its first and last character with one asterisk
   * for each character in between, for example {@code 1*********9} for {@code 123-45-6789}, and text of up to three
   * characters becomes asterisks only, one for each character. Characters are counted as code points. Any other value,
   * such as a number, a date, a Boolean, an enum constant or a JSON document, becomes {@code ****}. Null stays
   * {@code null}.
   */
  public static String maskSensitive(Object value) {
    if (value == null) {
      return "null";
    }
    if (!(value instanceof CharSequence)) {
      return FIXED_MASK;
    }
    String text = value.toString();
    int length = text.codePointCount(0, text.length());
    if (length <= FULL_MASK_MAX_LENGTH) {
      return "*".repeat(length);
    }
    return new StringBuilder(text.length())
      .appendCodePoint(text.codePointAt(0))
      .append("*".repeat(length - 2))
      .appendCodePoint(text.codePointBefore(text.length()))
      .toString();
  }

}
