package com.hj802.ott.support;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * One MySQL container shared by every integration test class in the JVM (Testcontainers removes it
 * at exit). Classes that commit data clear the tables they use before each test.
 */
public abstract class MySqlIntegrationTest {
  private static final MySQLContainer MYSQL =
      new MySQLContainer(
              DockerImageName.parse(imagePin("MYSQL_IMAGE")).asCompatibleSubstituteFor("mysql"))
          .withDatabaseName("ott_test")
          .withUsername("ott_test")
          .withPassword("test_only_password")
          .withCommand("--default-time-zone=+00:00");

  static {
    MYSQL.start();
  }

  @DynamicPropertySource
  static void databaseProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
    registry.add("spring.datasource.username", MYSQL::getUsername);
    registry.add("spring.datasource.password", MYSQL::getPassword);
    // Statement counts are asserted in tests; the per-session statistics log stays quiet.
    registry.add("spring.jpa.properties.hibernate.generate_statistics", () -> "true");
    registry.add(
        "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener",
        () -> "warn");
  }

  /** Deletes rows child tables first; FK checks stay on. */
  protected static void clearTables(JdbcTemplate jdbc) {
    for (String table :
        new String[] {
          "watch_progress", "work_genres", "videos", "seasons", "works", "genres", "users"
        }) {
      jdbc.update("DELETE FROM " + table);
    }
  }

  /** Image reference pinned in .env.versions, shared with Compose. */
  protected static String imagePin(String key) {
    Path versions = Path.of(System.getProperty("project.root"), ".env.versions");
    Properties properties = new Properties();
    try (InputStream input = Files.newInputStream(versions)) {
      properties.load(input);
      return properties.getProperty(key);
    } catch (IOException exception) {
      throw new IllegalStateException("Cannot read the shared image pins", exception);
    }
  }
}
