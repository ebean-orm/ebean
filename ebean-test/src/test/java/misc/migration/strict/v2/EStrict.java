package misc.migration.strict.v2;

import io.ebean.annotation.NotNull;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Adds a non-null column with no default value - rejected by strict mode.
 */
@Entity
@Table(name = "migtest_strict")
public class EStrict {

  @Id
  Integer id;

  String name;

  @NotNull
  String code;

  public Integer getId() {
    return id;
  }

  public void setId(Integer id) {
    this.id = id;
  }

  public String getName() {
    return name;
  }

  public void setName(String name) {
    this.name = name;
  }

  public String getCode() {
    return code;
  }

  public void setCode(String code) {
    this.code = code;
  }
}
