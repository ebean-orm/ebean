package misc.migration.array.v2;

import io.ebean.annotation.DbArray;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.tests.model.array.ArrayCode;
import org.tests.model.array.ArrayLongId;
import org.tests.model.array.ArrayUuidId;

import java.util.List;
import java.util.Set;

/**
 * Same table as v1 with the elements mapped by custom types.
 */
@Entity
@Table(name = "migtest_array_ids")
public class EArrayIds {

  @Id
  Integer id;

  @DbArray
  List<ArrayUuidId> uuidIds;

  @DbArray(nullable = false)
  Set<ArrayLongId> longIds;

  @DbArray(length = 500)
  List<ArrayCode> codes;
}
