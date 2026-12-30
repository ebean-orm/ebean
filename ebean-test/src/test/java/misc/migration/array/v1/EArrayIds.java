package misc.migration.array.v1;

import io.ebean.annotation.DbArray;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Arrays of built in types, used by DbMigrationCustomArrayTest.
 */
@Entity
@Table(name = "migtest_array_ids")
public class EArrayIds {

  @Id
  Integer id;

  @DbArray
  List<UUID> uuidIds;

  @DbArray(nullable = false)
  Set<Long> longIds;

  @DbArray(length = 500)
  List<String> codes;
}
