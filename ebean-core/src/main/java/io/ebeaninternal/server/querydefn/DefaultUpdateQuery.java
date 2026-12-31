package io.ebeaninternal.server.querydefn;

import io.ebean.ExpressionList;
import io.ebean.ProfileLocation;
import io.ebean.Query;
import io.ebean.UpdateQuery;
import io.ebean.core.type.ScalarType;
import io.ebeaninternal.server.deploy.BeanDescriptor;
import io.ebeaninternal.server.deploy.BeanProperty;
import io.ebeaninternal.server.el.ElPropertyValue;
import jakarta.persistence.PersistenceException;

/**
 * Default implementation of UpdateQuery.
 */
public final class DefaultUpdateQuery<T> implements UpdateQuery<T> {

  private final OrmUpdateProperties values = new OrmUpdateProperties();
  private final DefaultOrmQuery<T> query;
  private final BeanDescriptor<T> descriptor;

  public DefaultUpdateQuery(DefaultOrmQuery<T> query) {
    this.query = query;
    this.descriptor = query.descriptor();
    query.setUpdateProperties(values);
  }

  @Override
  public UpdateQuery<T> set(String property, Object value) {
    if (value == null) {
      values.setNull(property);
    } else {
      final BeanProperty beanProperty = descriptor.beanProperty(property);
      final ScalarType<Object> scalarType = (beanProperty == null) ? null: beanProperty.scalarType();
      values.set(property, value, scalarType, isSensitive(property));
    }
    return this;
  }

  /**
   * Return true if the property at the given path is sensitive. A path that does not resolve to a property, such as an
   * association path that ends in a column name, is not sensitive, so that set() accepts it as it did before.
   */
  private boolean isSensitive(String property) {
    try {
      ElPropertyValue elProperty = descriptor.elGetValue(property);
      return elProperty != null && elProperty.isSensitive();
    } catch (PersistenceException e) {
      return false;
    }
  }

  @Override
  public <P> UpdateQuery<T> set(Query.Property<P> property, P value) {
    return set(property.toString(), value);
  }

  @Override
  public UpdateQuery<T> setNull(Query.Property<?> property) {
    return setNull(property.toString());
  }

  @Override
  public UpdateQuery<T> setNull(String property) {
    values.setNull(property);
    return this;
  }

  @Override
  public UpdateQuery<T> setRaw(String propertyExpression) {
    values.setRaw(propertyExpression);
    return this;
  }

  @Override
  public UpdateQuery<T> setRaw(String propertyExpression, Object... vals) {
    values.setRaw(propertyExpression, vals);
    return this;
  }

  @Override
  public UpdateQuery<T> setProfileLocation(ProfileLocation profileLocation) {
    query.setProfileLocation(profileLocation);
    return this;
  }

  @Override
  public UpdateQuery<T> setLabel(String label) {
    query.setLabel(label);
    return this;
  }

  @Override
  public ExpressionList<T> where() {
    return query.where();
  }

  @Override
  public int update() {
    return query.update();
  }

  @Override
  public int getTimeout() {
    return query.timeout();
  }

  @Override
  public UpdateQuery<T> setTimeout(int secs) {
    query.setTimeout(secs);
    return this;
  }
}
