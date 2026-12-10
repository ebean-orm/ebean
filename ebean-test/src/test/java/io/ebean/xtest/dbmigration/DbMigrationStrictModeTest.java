package io.ebean.xtest.dbmigration;

import io.ebean.Database;
import io.ebean.dbmigration.DbMigration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DbMigrationStrictModeTest {

  @Test
  void addNotNullColumnWithoutDefault_strictModeFails_doesNotLeaveModelXml(@TempDir Path dir) throws IOException {
    Database v1 = database("strict-v1", misc.migration.strict.v1.EStrict.class);
    try {
      DbMigration migration = migration(dir, v1, "1.0");
      assertThat(migration.generateMigration()).isEqualTo("1.0__initial");
    } finally {
      v1.shutdown();
    }

    Database v2 = database("strict-v2", misc.migration.strict.v2.EStrict.class);
    try {
      DbMigration migration = migration(dir, v2, "1.1");
      assertThatThrownBy(migration::generateMigration)
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("non-null column with no default value")
        .hasMessageContaining("migtest_strict.code");

      Path modelDir = dir.resolve("migration/model");
      assertThat(modelDir.resolve("1.1.model.xml")).doesNotExist();
      assertThat(dir.resolve("migration/1.1.sql")).doesNotExist();

      // after relaxing strict mode the same version can be generated
      migration.setStrictMode(false);
      assertThat(migration.generateMigration()).isEqualTo("1.1");
      assertThat(modelDir.resolve("1.1.model.xml")).exists();
      assertThat(dir.resolve("migration/1.1.sql")).exists()
        .content().contains("add column code varchar(255) not null");
    } finally {
      v2.shutdown();
    }
  }

  private static DbMigration migration(Path dir, Database database, String version) {
    DbMigration migration = DbMigration.create();
    migration.setServer(database);
    migration.setPathToResources(dir.toString());
    migration.setMigrationPath("migration");
    migration.setVersion(version);
    return migration;
  }

  private static Database database(String name, Class<?> entityClass) {
    return Database.builder()
      .name(name)
      .register(false)
      .defaultDatabase(false)
      .offline(true)
      .databasePlatformName("h2")
      .classes(List.of(entityClass))
      .build();
  }
}
