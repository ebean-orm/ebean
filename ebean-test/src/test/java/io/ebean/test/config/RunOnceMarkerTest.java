package io.ebean.test.config;

import io.ebean.Database;
import io.ebean.DatabaseBuilder;
import io.ebean.test.config.platform.PlatformAutoConfig;
import org.junit.jupiter.api.Test;

import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

class RunOnceMarkerTest {

  @Test
  void configureEachDataSourceButOnlyInitializeOnce() {
    Properties properties = new Properties();
    properties.setProperty("ebean.test.platform", "h2");
    properties.setProperty("ebean.test.dbName", "reload");
    properties.setProperty("ebean.test.ddlMode", "migrationOnly");
    RunOnceMarker marker = new RunOnceMarker();
    DatabaseBuilder.Settings first = settings(properties);
    DatabaseBuilder.Settings second = settings(properties);

    marker.configure(new PlatformAutoConfig(null, settings(new Properties())));
    marker.configure(new PlatformAutoConfig(null, first));
    marker.configure(new PlatformAutoConfig(null, second));

    assertThat(first.getDataSourceConfig().getUrl()).isEqualTo("jdbc:h2:mem:reload");
    assertThat(first.getProperties()).containsEntry("ebean.db.migration.run", "true");
    assertThat(second.getDataSourceConfig()).isNotSameAs(first.getDataSourceConfig());
    assertThat(second.getDataSourceConfig().getUrl()).isEqualTo(first.getDataSourceConfig().getUrl());
    assertThat(second.getDataSourceConfig().getUsername()).isEqualTo("sa");
    assertThat(second.getProperties())
      .containsEntry("ebean.db.migration.run", "false")
      .containsEntry("ebean.db.ddl.generate", "false")
      .containsEntry("ebean.db.ddl.run", "false");
  }

  private DatabaseBuilder.Settings settings(Properties properties) {
    // Load the properties without consuming the shared test platform setup.
    return Database.builder().defaultDatabase(false).loadFromProperties(properties).defaultDatabase(true).settings();
  }
}
