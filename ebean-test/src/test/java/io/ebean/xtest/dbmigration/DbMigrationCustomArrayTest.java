package io.ebean.xtest.dbmigration;

import io.ebean.Database;
import io.ebean.annotation.Platform;
import io.ebean.dbmigration.DbMigration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.tests.model.array.ArrayCodeConverter;
import org.tests.model.array.ArrayLongIdConverter;
import org.tests.model.array.ArrayUuidIdConverter;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Migration generation for DbArray with elements mapped by custom types.
 */
class DbMigrationCustomArrayTest {

  @Test
  void generate(@TempDir Path dir) throws IOException {
    Database database = customTypes();
    try {
      assertThat(migration(dir, database, "1.0").generateMigration()).isEqualTo("1.0__initial");
      assertThat(migration(dir, database, "1.1").generateMigration()).isNull();
    } finally {
      database.shutdown();
    }

    assertThat(dir.resolve("migration/postgres/1.0__initial.sql")).content()
      .containsPattern("uuid_ids +uuid\\[],")
      .containsPattern("long_ids +bigint\\[] not null,")
      .containsPattern("codes +varchar\\[],");
    assertThat(dir.resolve("migration/h2/1.0__initial.sql")).content()
      .containsPattern("uuid_ids +uuid array,")
      .containsPattern("long_ids +bigint array not null,")
      .containsPattern("codes +varchar array,");
    assertThat(dir.resolve("migration/mysql/1.0__initial.sql")).content()
      .containsPattern("uuid_ids +varchar\\(1000\\),")
      .containsPattern("long_ids +varchar\\(1000\\) not null,")
      .containsPattern("codes +varchar\\(500\\),");
  }

  @Test
  void changeFromBuiltInToCustomType_hasNoMigration(@TempDir Path dir) throws IOException {
    Database builtIn = database("array-v1", misc.migration.array.v1.EArrayIds.class);
    try {
      assertThat(migration(dir, builtIn, "1.0").generateMigration()).isEqualTo("1.0__initial");
    } finally {
      builtIn.shutdown();
    }

    Database custom = customTypes();
    try {
      assertThat(migration(dir, custom, "1.1").generateMigration()).isNull();
    } finally {
      custom.shutdown();
    }
  }

  private static Database customTypes() {
    return database("array-v2", misc.migration.array.v2.EArrayIds.class,
      ArrayUuidIdConverter.class, ArrayLongIdConverter.class, ArrayCodeConverter.class);
  }

  private static DbMigration migration(Path dir, Database database, String version) {
    DbMigration migration = DbMigration.create();
    migration.setServer(database);
    migration.setPathToResources(dir.toString());
    migration.setMigrationPath("migration");
    migration.addPlatform(Platform.POSTGRES);
    migration.addPlatform(Platform.H2);
    migration.addPlatform(Platform.MYSQL);
    migration.setVersion(version);
    return migration;
  }

  private static Database database(String name, Class<?>... classes) {
    return Database.builder()
      .name(name)
      .register(false)
      .defaultDatabase(false)
      .offline(true)
      .databasePlatformName("postgres")
      .classes(List.of(classes))
      .build();
  }
}
