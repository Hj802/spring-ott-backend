package com.hj802.ott;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hj802.ott.catalog.entity.QGenre;
import com.hj802.ott.support.MySqlIntegrationTest;
import com.querydsl.jpa.impl.JPAQueryFactory;
import java.sql.SQLException;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
class InfrastructureIntegrationTest extends MySqlIntegrationTest {
  @Autowired private Flyway flyway;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private JPAQueryFactory queryFactory;
  @Autowired private MockMvc mvc;

  @Test
  void appliesAndValidatesTheReviewedSchema() {
    assertThat(flyway.validateWithResult().validationSuccessful).isTrue();
    assertThat(flyway.info().applied()).hasSize(1);
    assertThat(
            jdbc.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = DATABASE()",
                String.class))
        .contains("users", "works", "seasons", "videos", "genres", "work_genres", "watch_progress");
    assertThat(jdbc.queryForObject("SELECT @@session.time_zone", String.class)).isEqualTo("+00:00");
  }

  @Test
  @Transactional
  void generatesQTypesAndExecutesJpaQueriesAgainstMysql() {
    jdbc.update("INSERT INTO genres (name) VALUES (?)", "bootstrap-probe");
    QGenre genre = QGenre.genre;
    assertThat(
            queryFactory
                .select(genre.name)
                .from(genre)
                .where(genre.name.eq("bootstrap-probe"))
                .fetchOne())
        .isEqualTo("bootstrap-probe");
  }

  @Test
  @Transactional
  void enforcesCaseInsensitiveUniqueUsernames() {
    jdbc.update(
        "INSERT INTO users (username, password_hash) VALUES (?, ?)", "probe_user", "test_hash");
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "INSERT INTO users (username, password_hash) VALUES (?, ?)",
                    "PROBE_USER",
                    "test_hash"))
        .isInstanceOf(DataAccessException.class)
        .rootCause()
        .isInstanceOfSatisfying(
            SQLException.class, exception -> assertThat(exception.getErrorCode()).isEqualTo(1062));
  }

  @Test
  @Transactional
  void rejectsRolesOutsideTheCheckConstraint() {
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "INSERT INTO users (username, password_hash, role) VALUES (?, ?, ?)",
                    "probe_role",
                    "test_hash",
                    "ROOT"))
        .isInstanceOf(DataAccessException.class)
        .rootCause()
        .isInstanceOfSatisfying(
            SQLException.class, exception -> assertThat(exception.getErrorCode()).isEqualTo(3819));
  }

  @Test
  @Transactional
  void rejectsWatchProgressWithoutExistingParents() {
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "INSERT INTO watch_progress (user_id, video_id, position_seconds, last_watched_at)"
                        + " VALUES (?, ?, ?, CURRENT_TIMESTAMP(6))",
                    Long.MAX_VALUE,
                    Long.MAX_VALUE,
                    0))
        .isInstanceOf(DataAccessException.class)
        .rootCause()
        .isInstanceOfSatisfying(
            SQLException.class, exception -> assertThat(exception.getErrorCode()).isEqualTo(1452));
  }

  @Test
  void keepsNonApiEndpointsClosedAndCsrfEnabled() throws Exception {
    mvc.perform(get("/actuator/health"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("UP"))
        .andExpect(jsonPath("$.components").doesNotExist());
    mvc.perform(get("/actuator/prometheus"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
    mvc.perform(get("/api/works"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
    mvc.perform(post("/api/users"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
  }
}
