package com.hj802.ott.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.hj802.ott.support.AdminRequests;
import com.hj802.ott.support.CatalogFixture;
import com.hj802.ott.support.Concurrently;
import com.hj802.ott.support.MySqlIntegrationTest;
import java.sql.Connection;
import java.sql.Statement;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Admin genre API on real MySQL: name rules and UNIQUE conflicts, delete only when unlinked, and a
 * delete racing a link.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AdminGenreIntegrationTest extends MySqlIntegrationTest {
  @Autowired private MockMvc mvc;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ObjectMapper json;
  @Autowired private UserDetailsService userDetailsService;
  @Autowired private DataSource dataSource;

  private CatalogFixture fixture;
  private AdminRequests admin;

  @BeforeEach
  void prepare() {
    clearTables(jdbc);
    fixture = new CatalogFixture(jdbc);
    fixture.admin("admin");
    fixture.user("viewer");
    admin = new AdminRequests(mvc, userDetailsService.loadUserByUsername("admin"));
  }

  @Test
  void createsATrimmedGenre() throws Exception {
    MockHttpServletResponse response = create("{\"name\":\"  로맨스 코미디 \"}");
    assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(201);
    JsonNode body = json.readTree(response.getContentAsString());
    assertThat(body.propertyNames()).containsExactlyInAnyOrder("id", "name");
    assertThat(body.get("name").asString()).isEqualTo("로맨스 코미디");
    assertThat(names()).containsExactly("로맨스 코미디");
  }

  @Test
  void rejectsANameThatTheColumnCollationTreatsAsTheSame() throws Exception {
    assertThat(create("{\"name\":\"Drama\"}").getStatus()).isEqualTo(201);
    for (String same : List.of("{\"name\":\"drama\"}", "{\"name\":\" DRAMA \"}")) {
      MockHttpServletResponse response = create(same);
      assertThat(response.getStatus()).isEqualTo(409);
      assertThat(code(response)).isEqualTo("GENRE_NAME_TAKEN");
    }
    assertThat(names()).containsExactly("Drama");
  }

  @Test
  void letsOnlyOneOfTenConcurrentCreatesWithTheSameNameSucceed() throws Exception {
    List<MockHttpServletResponse> responses =
        Concurrently.run(10, i -> create("{\"name\":\"스릴러\"}"));
    assertThat(responses).filteredOn(r -> r.getStatus() == 201).hasSize(1);
    assertThat(responses)
        .filteredOn(r -> r.getStatus() == 409)
        .hasSize(9)
        .allSatisfy(r -> assertThat(code(r)).isEqualTo("GENRE_NAME_TAKEN"));
    assertThat(names()).containsExactly("스릴러");
  }

  @Test
  void renamesAGenreAndKeepsNamesUnique() throws Exception {
    long drama = fixture.genre("드라마");
    fixture.genre("액션");
    MockHttpServletResponse renamed =
        admin.send(HttpMethod.PATCH, "/api/admin/genres/" + drama, "{\"name\":\" 멜로 \"}");
    assertThat(renamed.getStatus()).isEqualTo(200);
    assertThat(json.readTree(renamed.getContentAsString()).get("name").asString()).isEqualTo("멜로");

    MockHttpServletResponse taken =
        admin.send(HttpMethod.PATCH, "/api/admin/genres/" + drama, "{\"name\":\"액션\"}");
    assertThat(taken.getStatus()).isEqualTo(409);
    assertThat(code(taken)).isEqualTo("GENRE_NAME_TAKEN");
    assertThat(names()).containsExactly("멜로", "액션");

    MockHttpServletResponse missing =
        admin.send(HttpMethod.PATCH, "/api/admin/genres/" + (drama + 100), "{\"name\":\"새\"}");
    assertThat(missing.getStatus()).isEqualTo(404);
  }

  @Test
  void deletesOnlyAnUnlinkedGenre() throws Exception {
    long unused = fixture.genre("미사용");
    long linked = fixture.genre("연결됨");
    fixture.link(fixture.work("작품", "MOVIE", "DRAFT", "2026-01-01"), linked);

    assertThat(delete(unused).getStatus()).isEqualTo(204);
    assertThat(delete(unused).getStatus()).isEqualTo(404);

    MockHttpServletResponse inUse = delete(linked);
    assertThat(inUse.getStatus()).isEqualTo(409);
    assertThat(code(inUse)).isEqualTo("RESOURCE_IN_USE");
    assertThat(names()).containsExactly("연결됨");
  }

  /**
   * A delete and a link of the same genre at the same time. The delete holds the genre row lock
   * while it checks for links and the link takes a shared lock on that row, so exactly one wins:
   * either the genre is deleted and the link is rejected (400), or the link is kept and the delete
   * is rejected (409). Never a dangling link or a 500.
   */
  @Test
  void neverLeavesALinkToADeletedGenreWhenDeleteAndLinkRace() throws Exception {
    long work = fixture.work("작품", "SERIES", "DRAFT", "2026-01-01");
    for (int round = 0; round < 10; round++) {
      long genre = fixture.genre("경쟁" + round);
      List<MockHttpServletResponse> responses =
          Concurrently.run(
              2,
              i ->
                  i == 0
                      ? delete(genre)
                      : admin.send(
                          HttpMethod.PUT,
                          "/api/admin/works/" + work + "/genres",
                          "{\"genreIds\":[" + genre + "]}"));
      int deleteStatus = responses.get(0).getStatus();
      int linkStatus = responses.get(1).getStatus();
      boolean genreExists = count("genres WHERE id = " + genre) == 1;
      boolean linkExists = count("work_genres WHERE genre_id = " + genre) == 1;
      if (deleteStatus == 204) {
        assertThat(linkStatus).as("round %d", round).isEqualTo(400);
        assertThat(genreExists || linkExists).isFalse();
      } else {
        assertThat(deleteStatus).as("round %d", round).isEqualTo(409);
        assertThat(linkStatus).isEqualTo(204);
        assertThat(genreExists && linkExists).isTrue();
      }
      jdbc.update("DELETE FROM work_genres");
    }
  }

  /**
   * The reverse order, fixed: a link transaction that is still open holds a shared lock on the
   * genre row. The delete waits for it instead of reading "no committed link" and deleting, then
   * sees the committed link and returns 409.
   */
  @Test
  void waitsForAnOpenLinkTransactionBeforeCheckingForLinks() throws Exception {
    long work = fixture.work("작품", "SERIES", "DRAFT", "2026-01-01");
    long genre = fixture.genre("대기");
    ExecutorService pool = Executors.newSingleThreadExecutor();
    try (Connection link = dataSource.getConnection()) {
      link.setAutoCommit(false);
      try (Statement statement = link.createStatement()) {
        statement.executeUpdate(
            "INSERT INTO work_genres (work_id, genre_id) VALUES (" + work + ", " + genre + ")");
      }
      Future<MockHttpServletResponse> deletion = pool.submit(() -> delete(genre));
      // Still blocked on the genre row lock while the link is uncommitted.
      Thread.sleep(500);
      assertThat(deletion.isDone()).isFalse();
      link.commit();
      MockHttpServletResponse response = deletion.get(10, TimeUnit.SECONDS);
      assertThat(response.getStatus()).isEqualTo(409);
      assertThat(code(response)).isEqualTo("RESOURCE_IN_USE");
    } finally {
      pool.shutdownNow();
    }
    assertThat(names()).containsExactly("대기");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{}",
        "{\"name\":null}",
        "{\"name\":\"   \"}",
        "{\"name\":7}",
        "{\"name\":\"123456789012345678901234567890123456789012345678901\"}",
        "{\"name\":\"액션\",\"id\":3}",
        "{\"name\":\"액션\",\"extra\":true}",
        "[\"액션\"]",
        "{\"name\":\"\\ud800\"}"
      })
  void rejectsInvalidBodiesWithoutCreatingAGenre(String body) throws Exception {
    MockHttpServletResponse response = create(body);
    assertThat(response.getStatus()).as(body).isEqualTo(400);
    assertThat(code(response)).isEqualTo("INVALID_REQUEST");
    assertThat(names()).isEmpty();
  }

  @Test
  void acceptsAFiftyCodePointNameCountedInCodePoints() throws Exception {
    String fifty = "😀".repeat(50);
    assertThat(create("{\"name\":\"" + fifty + "\"}").getStatus()).isEqualTo(201);
    assertThat(create("{\"name\":\"" + fifty + "😀\"}").getStatus()).isEqualTo(400);
  }

  @Test
  void requiresAnAdminAndTheCsrfToken() throws Exception {
    String body = "{\"name\":\"액션\"}";
    MockHttpServletResponse anonymous =
        mvc.perform(
                post("/api/admin/genres")
                    .with(csrf().asHeader())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body))
            .andReturn()
            .getResponse();
    assertThat(anonymous.getStatus()).isEqualTo(401);
    MockHttpServletResponse viewer =
        mvc.perform(
                post("/api/admin/genres")
                    .with(user(userDetailsService.loadUserByUsername("viewer")))
                    .with(csrf().asHeader())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body))
            .andReturn()
            .getResponse();
    assertThat(viewer.getStatus()).isEqualTo(403);
    assertThat(code(viewer)).isEqualTo("FORBIDDEN");
    MockHttpServletResponse noToken =
        mvc.perform(
                post("/api/admin/genres")
                    .with(user(userDetailsService.loadUserByUsername("admin")))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body))
            .andReturn()
            .getResponse();
    assertThat(noToken.getStatus()).isEqualTo(403);
    assertThat(code(noToken)).isEqualTo("CSRF_INVALID");
    assertThat(names()).isEmpty();
  }

  private MockHttpServletResponse create(String body) throws Exception {
    return admin.send(HttpMethod.POST, "/api/admin/genres", body);
  }

  private MockHttpServletResponse delete(long genreId) throws Exception {
    return admin.send(HttpMethod.DELETE, "/api/admin/genres/" + genreId, null);
  }

  private String code(MockHttpServletResponse response) {
    try {
      return json.readTree(response.getContentAsString()).get("code").asString();
    } catch (Exception exception) {
      throw new IllegalStateException(exception);
    }
  }

  private List<String> names() {
    return jdbc.queryForList("SELECT name FROM genres ORDER BY name", String.class);
  }

  private int count(String fromWhere) {
    return jdbc.queryForObject("SELECT COUNT(*) FROM " + fromWhere, Integer.class);
  }
}
