package io.ebeaninternal.api;

import io.ebeaninternal.server.deploy.BeanDescriptor;
import io.ebeaninternal.server.el.ElPropertyValue;
import io.ebeaninternal.server.persist.MultiValueWrapper;
import io.ebeaninternal.server.util.Str;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Expression bind values capture.
 */
public interface SpiExpressionBind {

  /**
   * Return the bean descriptor for the root type.
   */
  BeanDescriptor<?> descriptor();

  /**
   * Add an encryption key to bind to this request.
   */
  void addBindEncryptKey(Object encryptKey);

  /**
   * Add a bind value to this request.
   */
  void addBindValue(Object bindValue);

  /**
   * Add a bind value of a sensitive property. The value is bound as given, and the bind log shows the masked form that
   * {@link Str#maskSensitive(Object)} returns for it. Each value of a {@link MultiValueWrapper} is masked separately.
   */
  default void addBindSensitiveValue(Object bindValue) {
    if (bindValue instanceof MultiValueWrapper) {
      List<String> maskedValues = ((MultiValueWrapper) bindValue).getValues().stream()
        .map(Str::maskSensitive)
        .collect(Collectors.toList());
      addBindSensitiveValue(bindValue, new MultiValueWrapper(maskedValues, String.class));
    } else {
      addBindSensitiveValue(bindValue, Str.maskSensitive(bindValue));
    }
  }

  /**
   * Add a bind value of a sensitive property, and the masked form that the bind log shows instead of it. A caller that
   * adds wildcards, escape characters or a separator to the value passes the masked value with the same additions, so
   * that they are not counted as characters of the value: a search for the ending {@code 6789} is logged as
   * {@code %****}, not as {@code %***9}.
   */
  void addBindSensitiveValue(Object bindValue, Object maskedValue);

  /**
   * Add a bind value that is compared with the given property, which can be null.
   * <p>
   * The value of a sensitive property is added with {@link #addBindSensitiveValue(Object)}.
   */
  default void addBindValue(ElPropertyValue prop, Object bindValue) {
    if (prop != null && prop.isSensitive()) {
      addBindSensitiveValue(bindValue);
    } else {
      addBindValue(bindValue);
    }
  }

  /**
   * Escapes a string to use it as exact match in Like clause.
   */
  String escapeLikeString(String value);
}
