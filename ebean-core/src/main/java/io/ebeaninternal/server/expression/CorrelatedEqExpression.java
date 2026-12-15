package io.ebeaninternal.server.expression;

import io.ebean.event.BeanQueryRequest;
import io.ebeaninternal.api.*;
import io.ebeaninternal.server.core.OrmQueryRequest;
import io.ebeaninternal.server.el.ElPropertyDeploy;

/** Equality between a subquery property and a column of its enclosing query. */
public final class CorrelatedEqExpression extends AbstractExpression implements UnsupportedDocStoreExpression {

  private final Class<?> outerType;
  private final String outerAlias;
  private final String outerPath;
  private String outerColumn;

  public CorrelatedEqExpression(String innerPath, Class<?> outerType, String outerAlias, String outerPath) {
    super(innerPath);
    this.outerType = outerType;
    this.outerAlias = outerAlias;
    this.outerPath = outerPath;
  }

  @Override
  public SpiExpression copy() {
    return new CorrelatedEqExpression(propName, outerType, outerAlias, outerPath);
  }

  @Override
  public void prepareExpression(BeanQueryRequest<?> request) {
    var inner = (OrmQueryRequest<?>) request;
    var outer = inner.correlateTo(outerAlias);
    if (outer == null || outerType != outer.getBeanType() || !outerAlias.equals(outer.alias())) {
      throw new IllegalArgumentException("Expected enclosing EXISTS query " + outerType.getName() + " with alias " + outerAlias);
    }
    if (inner.query().alias() == null || outerAlias.equalsIgnoreCase(inner.query().alias())) {
      throw new IllegalArgumentException("Correlated EXISTS requires distinct explicit inner and outer aliases");
    }
    var property = outer.descriptor().elPropertyDeploy(outerPath);
    if (property == null || property.elPrefix() != null
      || !(ElPropertyDeploy.ROOT_ELPREFIX + property.dbColumn()).equals(property.elPlaceholder(false))) {
      throw new IllegalArgumentException("Outer property " + outerPath + " must map to a column on the enclosing root table");
    }
    outerColumn = property.dbColumn();
  }

  @Override
  public void addSql(SpiExpressionRequest request) {
    request.property(propName).append(" = ").append(outerAlias).append('.').append(outerColumn);
  }

  @Override
  public void queryPlanHash(StringBuilder builder) {
    builder.append("CorrelatedEq[").append(propName).append('=').append(outerType.getName())
      .append(':').append(outerAlias).append('.').append(outerPath).append(']');
  }

  @Override
  public void addBindValues(SpiExpressionBind request) {
    // Both operands are columns.
  }

  @Override
  public void queryBindKey(BindValuesKey key) {
    // No bind values.
  }

  @Override
  public boolean isSameByBind(SpiExpression other) {
    return true;
  }

  @Override
  public void writeDocQuery(DocQueryContext context) {
    throw new IllegalStateException("Correlated equality is not supported in document queries");
  }
}
