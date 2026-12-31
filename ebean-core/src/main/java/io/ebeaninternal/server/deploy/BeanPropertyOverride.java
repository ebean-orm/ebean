package io.ebeaninternal.server.deploy;

import io.ebean.util.StringHelper;
import io.ebeaninternal.server.core.InternString;

/**
 * Used hold meta data when a bean property is overridden.
 * <p>
 * Typically this is for Embedded Beans.
 * </p>
 */
final class BeanPropertyOverride {

  private final String dbColumn;
  private final boolean dbNullable;
  private final int dbLength;
  private final int dbScale;
  private final String dbColumnDefn;
  private final boolean sensitive;

  BeanPropertyOverride(String dbColumn, boolean dbNullable, int dbLength, int  dbScale, String dbColumnDefn, boolean sensitive) {
    this.dbColumn = InternString.intern(dbColumn);
    this.dbNullable = dbNullable;
    this.dbLength = dbLength;
    this.dbScale = dbScale;
    this.dbColumnDefn = dbColumnDefn;
    this.sensitive = sensitive;
  }

  String getDbColumn() {
    return dbColumn;
  }

  boolean isDbNullable() {
    return dbNullable;
  }

  int getDbLength() {
    return dbLength;
  }

  int getDbScale() {
    return dbScale;
  }

  String getDbColumnDefn() {
    return dbColumnDefn;
  }

  /**
   * Return true if the {@code @Embedded} property is sensitive, which makes the scalar properties of the embedded bean sensitive.
   */
  boolean isSensitive() {
    return sensitive;
  }

  String replace(String src, String srcDbColumn) {
    return StringHelper.replace(src, srcDbColumn, dbColumn);
  }
}
