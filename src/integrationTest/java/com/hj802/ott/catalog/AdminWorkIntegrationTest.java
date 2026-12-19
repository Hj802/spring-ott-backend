package com.hj802.ott.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.hj802.ott.support.AdminRequests;
import com.hj802.ott.support.CatalogFixture;
import com.hj802.ott.support.Concurrently;
import com.hj802.ott.support.MySqlIntegrationTest;
import jakarta.persistence.EntityManagerFactory;
import java.util.List;
import java.util.Map;
import java.util.stream.LongStream;
import java.util.stream.StreamSupport;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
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
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Admin work API on real MySQL: create with genre links in one transaction, strict bodies, admin
 * list and detail of every status, PATCH semantics, genre replacement and the delete rules.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AdminWorkIntegrationTest extends MySqlIntegrationTest {
  private static final String TIMESTAMP =
      "[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}\\.[0-9]{6}Z";
  private static final String VALID =
      "{\"title\":\" 별의 시리즈 \",\"kind\":\"SERIES\",\"synopsis\":\"  첫 줄\\n둘째 줄 \","
          + "\"releaseDate\":\"2026-03-01\"";

  @Autowired private MockMvc mvc;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ObjectMapper json;
  @Autowired private UserDetailsService userDetailsService;
  @Autowired private EntityManagerFactory entityManagerFactory;

  private CatalogFixture fixture;
  private AdminRequests admin;
  private UserDetails viewer;
  private long drama;
  private long action;

  @BeforeEach
  void prepare() {
    clearTables(jdbc);
    fixture = new CatalogFixture(jdbc);
    fixture.admin("admin");
    fixture.user("viewer");
    admin = new AdminRequests(mvc, userDetailsService.loadUserByUsername("admin"));
    viewer = userDetailsService.loadUserByUsername("viewer");
    drama = fixture.genre("드라마");
    action = fixture.genre("액션");
  }

  @Test
  void createsADraftWithItsGenreLinksInOneRequest() throws Exception {
    MockHttpServletResponse response =
        create(
            VALID
                + ",\"posterKey\":\"posters/star-1.jpg\",\"genreIds\":["
                + action
                + ","
                + drama
                + "]}");
    assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(201);
    JsonNode body = json.readTree(response.getContentAsString());
    assertThat(body.propertyNames()).containsExactlyInAnyOrder("id", "status");
    long id = body.get("id").asLong();
    assertThat(body.get("status").asString()).isEqualTo("DRAFT");
    assertThat(response.getHeader("Location")).isEqualTo("/api/admin/works/" + id);

    Map<String, Object> row =
        jdbc.queryForMap("SELECT title, synopsis, poster_key, status FROM works WHERE id = ?", id);
    // The title is trimmed; the synopsis is kept exactly as sent.
    assertThat(row)
        .containsEntry("title", "별의 시리즈")
        .containsEntry("synopsis", "  첫 줄\n둘째 줄 ")
        .containsEntry("poster_key", "posters/star-1.jpg")
        .containsEntry("status", "DRAFT");
    assertThat(linkedGenres(id)).containsExactly(drama, action);
    // A draft is not visible to users.
    assertThat(asViewer("/api/works/" + id).getStatus()).isEqualTo(404);
  }

  @Test
  void defaultsToNoPosterAndNoGenres() throws Exception {
    long id = createdId(VALID + "}");
    JsonNode detail = ok(admin.get("/api/admin/works/" + id));
    assertThat(detail.get("posterKey").isNull()).isTrue();
    assertThat(detail.get("posterUrl").asString()).isEqualTo("/images/default-poster.jpg");
    assertThat(detail.get("genres")).isEmpty();
  }

  @Test
  void rollsBackTheWorkWhenAGenreDoesNotExist() throws Exception {
    MockHttpServletResponse response =
        create(VALID + ",\"genreIds\":[" + drama + "," + (action + 100) + "]}");
    assertThat(response.getStatus()).isEqualTo(400);
    assertThat(body(response).get("errors").get(0).get("field").asString()).isEqualTo("genreIds");
    assertThat(count("works")).isZero();
    assertThat(count("work_genres")).isZero();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"kind\":\"SERIES\",\"synopsis\":\"소개\",\"releaseDate\":\"2026-03-01\"}",
        "\"title\":\"   \"",
        "\"title\":12",
        "\"kind\":\"movie\"",
        "\"kind\":null",
        "\"synopsis\":\" \\n \"",
        "\"synopsis\":null",
        "\"releaseDate\":\"2026-02-30\"",
        "\"releaseDate\":\"0999-12-31\"",
        "\"releaseDate\":\"2026-3-01\"",
        "\"releaseDate\":\"2026-03-01T00:00:00Z\"",
        "\"posterKey\":\"../secret.jpg\"",
        "\"posterKey\":\"posters/../secret.jpg\"",
        "\"posterKey\":\"posters/./a.jpg\"",
        "\"posterKey\":\"/posters/a.jpg\"",
        "\"posterKey\":\"posters//a.jpg\"",
        "\"posterKey\":\"posters/a.jpg/\"",
        "\"posterKey\":\"posters\\\\a.jpg\"",
        "\"posterKey\":\"posters/a%2e.jpg\"",
        "\"posterKey\":\"https://evil.example/a.jpg\"",
        "\"posterKey\":\"\"",
        "\"genreIds\":null",
        "\"genreIds\":[1,1]",
        "\"genreIds\":[0]",
        "\"genreIds\":[\"1\"]",
        "\"genreIds\":[1.5]",
        "\"genreIds\":[9223372036854775808]",
        "\"status\":\"PUBLISHED\"",
        "\"id\":1"
      })
  void rejectsInvalidCreateBodiesWithoutWritingAnything(String change) throws Exception {
    String body = change.startsWith("{") ? change : override(change);
    MockHttpServletResponse response = create(body);
    assertThat(response.getStatus())
        .as(body + " -> " + response.getContentAsString())
        .isEqualTo(400);
    assertThat(body(response).get("code").asString()).isEqualTo("INVALID_REQUEST");
    assertThat(count("works")).isZero();
  }

  @Test
  void checksLengthLimitsInCodePoints() throws Exception {
    String title200 = "😀".repeat(200);
    assertThat(create(override("\"title\":\"" + title200 + "\"")).getStatus()).isEqualTo(201);
    assertThat(create(override("\"title\":\"" + title200 + "가\"")).getStatus()).isEqualTo(400);
    String synopsis = "가".repeat(10_000);
    assertThat(create(override("\"synopsis\":\"" + synopsis + "\"")).getStatus()).isEqualTo(201);
    assertThat(create(override("\"synopsis\":\"" + synopsis + "가\"")).getStatus()).isEqualTo(400);
    String key = "a".repeat(512);
    assertThat(create(override("\"posterKey\":\"" + key + "\"")).getStatus()).isEqualTo(201);
    assertThat(create(override("\"posterKey\":\"" + key + "a\"")).getStatus()).isEqualTo(400);
    String fiftyOne =
        String.join(",", LongStream.rangeClosed(1, 51).mapToObj(String::valueOf).toList());
    assertThat(create(override("\"genreIds\":[" + fiftyOne + "]")).getStatus()).isEqualTo(400);
  }

  @Test
  void showsChildrenOfEveryStatusInTheAdminDetail() throws Exception {
    long series = fixture.work("시리즈", "SERIES", "ARCHIVED", "2025-01-01", "posters/s.jpg");
    fixture.link(series, action);
    fixture.link(series, drama);
    long season2 = fixture.season(series, 2, "시즌 2");
    long season1 = fixture.season(series, 1, "시즌 1");
    fixture.episode(series, season1, 1, "DRAFT", 1000);
    long movie = fixture.work("영화", "MOVIE", "DRAFT", "2025-01-01");
    long movieVideo = fixture.movieVideo(movie, "DRAFT", 6000);

    Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
    statistics.clear();
    JsonNode detail = ok(admin.get("/api/admin/works/" + series));
    assertThat(statistics.getPrepareStatementCount()).isEqualTo(3);
    assertThat(detail.propertyNames())
        .containsExactlyInAnyOrder(
            "id",
            "kind",
            "title",
            "synopsis",
            "posterKey",
            "posterUrl",
            "releaseDate",
            "status",
            "genres",
            "seasons",
            "movieVideo",
            "createdAt",
            "updatedAt");
    assertThat(detail.get("status").asString()).isEqualTo("ARCHIVED");
    assertThat(detail.get("posterKey").asString()).isEqualTo("posters/s.jpg");
    assertThat(detail.get("posterUrl").asString()).isEqualTo("/media/posters/posters/s.jpg");
    assertThat(names(detail.get("genres"), "name")).containsExactly("드라마", "액션");
    assertThat(names(detail.get("seasons"), "id"))
        .containsExactly(String.valueOf(season1), String.valueOf(season2));
    assertThat(detail.get("seasons").get(0).propertyNames())
        .containsExactlyInAnyOrder(
            "id", "workId", "seasonNumber", "title", "synopsis", "releaseDate");
    assertThat(detail.get("movieVideo").isNull()).isTrue();
    assertThat(detail.get("createdAt").asString()).matches(TIMESTAMP);
    assertThat(detail.get("updatedAt").asString()).matches(TIMESTAMP);

    JsonNode movieDetail = ok(admin.get("/api/admin/works/" + movie));
    JsonNode video = movieDetail.get("movieVideo");
    assertThat(video.get("id").asLong()).isEqualTo(movieVideo);
    assertThat(video.get("status").asString()).isEqualTo("DRAFT");
    assertThat(video.get("storageKey").asString()).isEqualTo("videos/" + movie + ".mp4");
    assertThat(video.get("seasonId").isNull()).isTrue();
    assertThat(video.get("createdAt").asString()).matches(TIMESTAMP);
    assertThat(movieDetail.get("seasons")).isEmpty();

    assertThat(admin.get("/api/admin/works/" + (movie + 100)).getStatus()).isEqualTo(404);
    assertThat(admin.get("/api/admin/works/abc").getStatus()).isEqualTo(400);
    assertThat(admin.get("/api/admin/works/" + movie + "?x=1").getStatus()).isEqualTo(400);
  }

  @Test
  void listsWorksOfEveryStatusAndFiltersByStatus() throws Exception {
    long published = fixture.work("공개", "MOVIE", "PUBLISHED", "2026-01-01");
    long draft = fixture.work("초안", "SERIES", "DRAFT", "2026-02-01");
    long archived = fixture.work("보관", "MOVIE", "ARCHIVED", "2025-01-01");
    fixture.link(archived, drama);

    JsonNode all = ok(admin.get("/api/admin/works"));
    assertThat(ids(all)).containsExactly(draft, published, archived);
    assertThat(all.get("items").get(0).propertyNames())
        .containsExactlyInAnyOrder("id", "title", "posterUrl", "kind", "status", "releaseDate");
    assertThat(all.get("items").get(0).get("status").asString()).isEqualTo("DRAFT");
    assertThat(ids(ok(admin.get("/api/admin/works?status=DRAFT")))).containsExactly(draft);
    assertThat(ids(ok(admin.get("/api/admin/works?kind=MOVIE&status=ARCHIVED"))))
        .containsExactly(archived);
    assertThat(ids(ok(admin.get("/api/admin/works?genreId=" + drama)))).containsExactly(archived);
    assertThat(ids(ok(admin.get("/api/admin/works?year=2026&size=1")))).containsExactly(draft);
    for (String bad :
        List.of(
            "status=draft", "status=", "page=-1", "unknown=1", "status=DRAFT&status=ARCHIVED")) {
      assertThat(admin.get("/api/admin/works?" + bad).getStatus()).as(bad).isEqualTo(400);
    }
  }

  @Test
  void patchesOnlyTheSentFieldsAndClearsThePosterWithNull() throws Exception {
    long id = createdId(VALID + ",\"posterKey\":\"posters/a.jpg\"}");
    String before = ok(admin.get("/api/admin/works/" + id)).get("updatedAt").asString();

    JsonNode changed = ok(patch(id, "{\"title\":\" 새 제목 \",\"posterKey\":null}"));
    assertThat(changed.get("title").asString()).isEqualTo("새 제목");
    assertThat(changed.get("posterKey").isNull()).isTrue();
    assertThat(changed.get("posterUrl").asString()).isEqualTo("/images/default-poster.jpg");
    assertThat(changed.get("synopsis").asString()).isEqualTo("  첫 줄\n둘째 줄 ");
    assertThat(changed.get("releaseDate").asString()).isEqualTo("2026-03-01");
    assertThat(changed.get("kind").asString()).isEqualTo("SERIES");
    assertThat(changed.get("updatedAt").asString()).isGreaterThan(before);

    JsonNode dated = ok(patch(id, "{\"releaseDate\":\"2020-12-31\",\"synopsis\":\"짧게\"}"));
    assertThat(dated.get("title").asString()).isEqualTo("새 제목");
    assertThat(dated.get("releaseDate").asString()).isEqualTo("2020-12-31");
    assertThat(dated.get("synopsis").asString()).isEqualTo("짧게");
  }

  @Test
  void allowsEditingTheTextOfAnArchivedWork() throws Exception {
    long archived = fixture.work("보관", "MOVIE", "ARCHIVED", "2025-01-01");
    assertThat(ok(patch(archived, "{\"title\":\"보관 수정\"}")).get("status").asString())
        .isEqualTo("ARCHIVED");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{}",
        "{\"title\":null}",
        "{\"synopsis\":null}",
        "{\"releaseDate\":null}",
        "{\"kind\":\"MOVIE\"}",
        "{\"status\":\"PUBLISHED\"}",
        "{\"genreIds\":[]}",
        "{\"title\":\"제목\",\"extra\":1}",
        "{\"posterKey\":\"../a.jpg\"}",
        "[]",
        "null"
      })
  void rejectsInvalidPatchBodiesWithoutChangingTheWork(String body) throws Exception {
    long id = createdId(VALID + "}");
    MockHttpServletResponse response = patch(id, body);
    assertThat(response.getStatus()).as(body).isEqualTo(400);
    assertThat(jdbc.queryForObject("SELECT title FROM works WHERE id = ?", String.class, id))
        .isEqualTo("별의 시리즈");
  }

  @Test
  void namesReadOnlyFieldsInThePatchError() throws Exception {
    long id = createdId(VALID + "}");
    JsonNode error = body(patch(id, "{\"kind\":\"MOVIE\"}"));
    assertThat(error.get("errors").get(0).get("field").asString()).isEqualTo("kind");
    assertThat(error.get("errors").get(0).get("message").asString()).contains("변경할 수 없는");
    assertThat(patch(id + 100, "{\"title\":\"없음\"}").getStatus()).isEqualTo(404);
  }

  @Test
  void replacesTheWholeGenreSet() throws Exception {
    long id = createdId(VALID + ",\"genreIds\":[" + drama + "]}");
    assertThat(putGenres(id, "{\"genreIds\":[" + action + "]}").getStatus()).isEqualTo(204);
    assertThat(linkedGenres(id)).containsExactly(action);

    MockHttpServletResponse unknown =
        putGenres(id, "{\"genreIds\":[" + drama + "," + (action + 100) + "]}");
    assertThat(unknown.getStatus()).isEqualTo(400);
    assertThat(linkedGenres(id)).containsExactly(action);

    assertThat(putGenres(id, "{\"genreIds\":[]}").getStatus()).isEqualTo(204);
    assertThat(linkedGenres(id)).isEmpty();

    assertThat(putGenres(id, "{}").getStatus()).isEqualTo(400);
    assertThat(putGenres(id, "{\"genreIds\":null}").getStatus()).isEqualTo(400);
    assertThat(putGenres(id + 100, "{\"genreIds\":[]}").getStatus()).isEqualTo(404);
  }

  @Test
  void deletesOnlyAnEmptyDraftTogetherWithItsLinks() throws Exception {
    long draft = createdId(VALID + ",\"genreIds\":[" + drama + "]}");
    assertThat(delete(draft).getStatus()).isEqualTo(204);
    assertThat(count("works")).isZero();
    assertThat(count("work_genres")).isZero();
    assertThat(delete(draft).getStatus()).isEqualTo(404);

    long published = fixture.work("공개", "MOVIE", "PUBLISHED", "2026-01-01");
    MockHttpServletResponse notDraft = delete(published);
    assertThat(notDraft.getStatus()).isEqualTo(409);
    assertThat(body(notDraft).get("code").asString()).isEqualTo("INVALID_STATE");

    long withSeason = fixture.work("시즌 있음", "SERIES", "DRAFT", "2026-01-01");
    fixture.season(withSeason, 1, "시즌 1");
    MockHttpServletResponse inUse = delete(withSeason);
    assertThat(inUse.getStatus()).isEqualTo(409);
    assertThat(body(inUse).get("code").asString()).isEqualTo("RESOURCE_IN_USE");

    long withVideo = fixture.work("본편 있음", "MOVIE", "DRAFT", "2026-01-01");
    fixture.movieVideo(withVideo, "DRAFT", 100);
    assertThat(body(delete(withVideo)).get("code").asString()).isEqualTo("RESOURCE_IN_USE");
    assertThat(count("works")).isEqualTo(3);
  }

  /** The row lock makes later requests re-read the state: one delete wins, the rest see 404. */
  @Test
  void deletesOnceWhenTenDeletesRace() throws Exception {
    long draft = createdId(VALID + ",\"genreIds\":[" + drama + "," + action + "]}");
    List<MockHttpServletResponse> responses = Concurrently.run(10, i -> delete(draft));
    assertThat(responses).filteredOn(r -> r.getStatus() == 204).hasSize(1);
    assertThat(responses).filteredOn(r -> r.getStatus() == 404).hasSize(9);
    assertThat(count("works")).isZero();
  }

  @Test
  void requiresAnAdminJsonAndTheCsrfToken() throws Exception {
    assertThat(mvc.perform(get("/api/admin/works")).andReturn().getResponse().getStatus())
        .isEqualTo(401);
    MockHttpServletResponse forbidden = asViewer("/api/admin/works");
    assertThat(forbidden.getStatus()).isEqualTo(403);
    assertThat(body(forbidden).get("code").asString()).isEqualTo("FORBIDDEN");

    MockHttpServletResponse noToken =
        mvc.perform(
                post("/api/admin/works")
                    .with(user(userDetailsService.loadUserByUsername("admin")))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(VALID + "}"))
            .andReturn()
            .getResponse();
    assertThat(noToken.getStatus()).isEqualTo(403);
    assertThat(body(noToken).get("code").asString()).isEqualTo("CSRF_INVALID");

    MockHttpServletResponse text =
        mvc.perform(
                post("/api/admin/works")
                    .with(user(userDetailsService.loadUserByUsername("admin")))
                    .with(csrf().asHeader())
                    .contentType(MediaType.TEXT_PLAIN)
                    .content(VALID + "}"))
            .andReturn()
            .getResponse();
    assertThat(text.getStatus()).isEqualTo(415);
    assertThat(count("works")).isZero();
  }

  private static String override(String field) {
    String name = field.substring(0, field.indexOf(':'));
    JsonNode base = new ObjectMapper().readTree(VALID + "}");
    StringBuilder body = new StringBuilder("{");
    for (String property : base.propertyNames()) {
      if (!("\"" + property + "\"").equals(name)) {
        body.append('"').append(property).append("\":").append(base.get(property)).append(',');
      }
    }
    return body.append(field).append('}').toString();
  }

  private MockHttpServletResponse create(String body) throws Exception {
    return admin.send(HttpMethod.POST, "/api/admin/works", body);
  }

  private long createdId(String body) throws Exception {
    MockHttpServletResponse response = create(body);
    assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(201);
    return body(response).get("id").asLong();
  }

  private MockHttpServletResponse patch(long id, String body) throws Exception {
    return admin.send(HttpMethod.PATCH, "/api/admin/works/" + id, body);
  }

  private MockHttpServletResponse putGenres(long id, String body) throws Exception {
    return admin.send(HttpMethod.PUT, "/api/admin/works/" + id + "/genres", body);
  }

  private MockHttpServletResponse delete(long id) throws Exception {
    return admin.send(HttpMethod.DELETE, "/api/admin/works/" + id, null);
  }

  private MockHttpServletResponse asViewer(String path) throws Exception {
    return mvc.perform(get(path).with(user(viewer))).andReturn().getResponse();
  }

  private JsonNode ok(MockHttpServletResponse response) throws Exception {
    assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(200);
    return body(response);
  }

  private JsonNode body(MockHttpServletResponse response) throws Exception {
    return json.readTree(response.getContentAsString());
  }

  private List<Long> linkedGenres(long workId) {
    return jdbc.queryForList(
        "SELECT genre_id FROM work_genres WHERE work_id = ? ORDER BY genre_id", Long.class, workId);
  }

  private int count(String table) {
    return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
  }

  private static List<Long> ids(JsonNode page) {
    return StreamSupport.stream(page.get("items").spliterator(), false)
        .map(item -> item.get("id").asLong())
        .toList();
  }

  private static List<String> names(JsonNode array, String field) {
    return StreamSupport.stream(array.spliterator(), false)
        .map(item -> item.get(field).asString())
        .toList();
  }
}
