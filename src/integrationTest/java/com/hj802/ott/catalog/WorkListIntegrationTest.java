package com.hj802.ott.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.hj802.ott.support.MySqlIntegrationTest;
import jakarta.persistence.EntityManagerFactory;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.SimpleJdbcInsert;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Work and genre list contract on real MySQL: published-only visibility, order and tie breaks,
 * lookahead paging, AND filters, literal LIKE text and the number of SQL statements per request.
 */
@SpringBootTest
@AutoConfigureMockMvc
class WorkListIntegrationTest extends MySqlIntegrationTest {
  @Autowired private MockMvc mvc;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ObjectMapper json;
  @Autowired private UserDetailsService userDetailsService;
  @Autowired private EntityManagerFactory entityManagerFactory;

  private UserDetails viewer;
  private long drama;
  private long comedy;
  private long emptyGenre;
  private long moonSeries;
  private long moonMovie;
  private long space;
  private long newYear;
  private long percent;
  private long underscore;
  private long similar;

  @BeforeEach
  void prepare() {
    clearTables(jdbc);
    jdbc.update(
        "INSERT INTO users (username, password_hash) VALUES ('viewer', 'unused-test-hash')");
    viewer = userDetailsService.loadUserByUsername("viewer");

    drama = insertGenre("드라마");
    comedy = insertGenre("코미디");
    long sf = insertGenre("SF");
    emptyGenre = insertGenre("빈 장르");

    moonSeries = insertWork("달의 연인", "SERIES", "PUBLISHED", "2026-03-01", "posters/moon.jpg");
    moonMovie = insertWork("달빛 영화", "MOVIE", "PUBLISHED", "2026-03-01", null);
    space = insertWork("우주 탐사", "MOVIE", "PUBLISHED", "2025-12-31", null);
    newYear = insertWork("새해 첫날", "SERIES", "PUBLISHED", "2025-01-01", null);
    percent = insertWork("100% 진심", "MOVIE", "PUBLISHED", "2024-06-01", null);
    underscore = insertWork("a_b test", "MOVIE", "PUBLISHED", "2024-05-01", null);
    similar = insertWork("axb test", "MOVIE", "PUBLISHED", "2024-04-01", null);
    long draft = insertWork("달 초안", "SERIES", "DRAFT", "2026-05-01", null);
    long archived = insertWork("달 보관", "MOVIE", "ARCHIVED", "2026-04-01", null);

    link(moonSeries, drama);
    link(moonSeries, comedy);
    link(moonMovie, drama);
    link(space, sf);
    link(newYear, comedy);
    link(draft, drama);
    link(archived, drama);
  }

  @Test
  void listsOnlyPublishedWorksNewestFirstWithIdTieBreak() throws Exception {
    JsonNode page = list();
    // Same release date: the larger ID comes first.
    assertThat(ids(page))
        .containsExactly(moonMovie, moonSeries, space, newYear, percent, underscore, similar);
    assertThat(page.get("page").asInt()).isZero();
    assertThat(page.get("size").asInt()).isEqualTo(20);
    assertThat(page.get("hasNext").asBoolean()).isFalse();

    JsonNode card = page.get("items").get(1);
    assertThat(card.propertyNames()).containsExactlyInAnyOrder("id", "title", "posterUrl", "kind");
    assertThat(card.get("title").asString()).isEqualTo("달의 연인");
    assertThat(card.get("kind").asString()).isEqualTo("SERIES");
    assertThat(card.get("posterUrl").asString()).isEqualTo("/media/posters/posters/moon.jpg");
    assertThat(page.get("items").get(0).get("posterUrl").asString())
        .isEqualTo("/images/default-poster.jpg");
  }

  @Test
  void pagesWithLookaheadInsteadOfCount() throws Exception {
    JsonNode first = list("size", "3");
    assertThat(ids(first)).containsExactly(moonMovie, moonSeries, space);
    assertThat(first.get("hasNext").asBoolean()).isTrue();

    JsonNode second = list("size", "3", "page", "1");
    assertThat(ids(second)).containsExactly(newYear, percent, underscore);
    assertThat(second.get("hasNext").asBoolean()).isTrue();

    JsonNode last = list("size", "3", "page", "2");
    assertThat(ids(last)).containsExactly(similar);
    assertThat(last.get("hasNext").asBoolean()).isFalse();

    JsonNode exact = list("size", "7");
    assertThat(ids(exact)).hasSize(7);
    assertThat(exact.get("hasNext").asBoolean()).isFalse();

    for (String beyond : List.of("999", String.valueOf(Integer.MAX_VALUE))) {
      JsonNode empty = list("page", beyond, "size", "100");
      assertThat(ids(empty)).isEmpty();
      assertThat(empty.get("hasNext").asBoolean()).isFalse();
    }
  }

  @Test
  void combinesFiltersWithAnd() throws Exception {
    assertThat(ids(list("q", "달"))).containsExactly(moonMovie, moonSeries);
    assertThat(ids(list("q", "  달 "))).containsExactly(moonMovie, moonSeries);
    // A work linked to two genres appears once.
    assertThat(ids(list("genreId", String.valueOf(comedy)))).containsExactly(moonSeries, newYear);
    assertThat(ids(list("genreId", String.valueOf(drama)))).containsExactly(moonMovie, moonSeries);
    assertThat(ids(list("genreId", String.valueOf(emptyGenre)))).isEmpty();
    assertThat(ids(list("genreId", "999999999"))).isEmpty();
    // Year boundaries: December 31 and January 1 belong to the same year.
    assertThat(ids(list("year", "2025"))).containsExactly(space, newYear);
    assertThat(ids(list("kind", "SERIES"))).containsExactly(moonSeries, newYear);
    assertThat(
            ids(list("q", "달", "kind", "MOVIE", "year", "2026", "genreId", String.valueOf(drama))))
        .containsExactly(moonMovie);
  }

  @Test
  void matchesLikeWildcardsAsLiteralText() throws Exception {
    assertThat(ids(list("q", "%"))).containsExactly(percent);
    assertThat(ids(list("q", "_"))).containsExactly(underscore);
    assertThat(ids(list("q", "a_b"))).containsExactly(underscore);
  }

  static List<Object[]> invalidQueries() {
    return List.of(
        new Object[] {new String[] {"size", "0"}, "size"},
        new Object[] {new String[] {"size", "101"}, "size"},
        new Object[] {new String[] {"size", ""}, "size"},
        new Object[] {new String[] {"size", "1.5"}, "size"},
        new Object[] {new String[] {"page", "-1"}, "page"},
        new Object[] {new String[] {"page", "abc"}, "page"},
        new Object[] {new String[] {"page", "2147483648"}, "page"},
        new Object[] {new String[] {"kind", "movie"}, "kind"},
        new Object[] {new String[] {"year", "999"}, "year"},
        new Object[] {new String[] {"year", "10000"}, "year"},
        new Object[] {new String[] {"genreId", "0"}, "genreId"},
        new Object[] {new String[] {"genreId", "9223372036854775808"}, "genreId"},
        new Object[] {new String[] {"q", ""}, "q"},
        new Object[] {new String[] {"q", "   "}, "q"},
        new Object[] {new String[] {"q", "가".repeat(201)}, "q"},
        new Object[] {new String[] {"status", "PUBLISHED"}, "status"},
        new Object[] {new String[] {"unknown", "1"}, "unknown"},
        new Object[] {new String[] {"size", "1", "size", "2"}, "size"});
  }

  @ParameterizedTest
  @MethodSource("invalidQueries")
  void rejectsInvalidQueryParameters(String[] query, String field) throws Exception {
    var result = mvc.perform(withQuery(get("/api/works"), query).with(user(viewer))).andReturn();
    assertThat(result.getResponse().getStatus()).isEqualTo(400);
    JsonNode body = json.readTree(result.getResponse().getContentAsString());
    assertThat(body.get("code").asString()).isEqualTo("INVALID_REQUEST");
    assertThat(body.get("errors").get(0).get("field").asString()).isEqualTo(field);
  }

  @Test
  void acceptsTheLargestAllowedTitleSearch() throws Exception {
    assertThat(ids(list("q", "가".repeat(200)))).isEmpty();
  }

  @Test
  void runsOneSqlStatementPerListRequest() throws Exception {
    Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
    for (String[] query :
        List.of(
            new String[] {},
            new String[] {"q", "달", "kind", "MOVIE", "year", "2026", "genreId", "1"},
            new String[] {"page", "1", "size", "3"})) {
      statistics.clear();
      list(query);
      assertThat(statistics.getPrepareStatementCount()).as(String.join(",", query)).isEqualTo(1);
    }
  }

  @Test
  void returnsEveryWorkAcrossPagesBeyondTwoHundredItems() throws Exception {
    clearTables(jdbc);
    jdbc.update(
        "INSERT INTO users (username, password_hash) VALUES ('viewer', 'unused-test-hash')");
    viewer = userDetailsService.loadUserByUsername("viewer");
    List<long[]> expected = new ArrayList<>();
    LocalDate start = LocalDate.of(2020, 1, 1);
    for (int i = 0; i < 250; i++) {
      // Every 5 works share a date so the ID tie break is exercised throughout.
      LocalDate date = start.plusDays(i / 5);
      long id = insertWork("작품 " + i, i % 2 == 0 ? "MOVIE" : "SERIES", "PUBLISHED", date, null);
      expected.add(new long[] {date.toEpochDay(), id});
    }
    insertWork("숨김 초안", "MOVIE", "DRAFT", "2030-01-01", null);
    expected.sort(
        Comparator.<long[]>comparingLong(row -> row[0])
            .thenComparingLong(row -> row[1])
            .reversed());

    Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
    List<Long> seen = new ArrayList<>();
    List<Boolean> hasNext = new ArrayList<>();
    for (int page = 0; page < 3; page++) {
      statistics.clear();
      JsonNode body = list("page", String.valueOf(page), "size", "100");
      assertThat(statistics.getPrepareStatementCount()).isEqualTo(1);
      seen.addAll(ids(body));
      hasNext.add(body.get("hasNext").asBoolean());
    }
    assertThat(hasNext).containsExactly(true, true, false);
    assertThat(seen).containsExactlyElementsOf(expected.stream().map(row -> row[1]).toList());
  }

  @Test
  void listsAllGenresByNameIncludingUnusedOnes() throws Exception {
    JsonNode all = getJson("/api/genres");
    assertThat(names(all)).containsExactly("SF", "드라마", "빈 장르", "코미디");
    assertThat(all.get("hasNext").asBoolean()).isFalse();

    JsonNode first = getJson("/api/genres", "size", "2");
    assertThat(names(first)).containsExactly("SF", "드라마");
    assertThat(first.get("hasNext").asBoolean()).isTrue();
    JsonNode second = getJson("/api/genres", "size", "2", "page", "1");
    assertThat(names(second)).containsExactly("빈 장르", "코미디");
    assertThat(second.get("hasNext").asBoolean()).isFalse();

    var invalid =
        mvc.perform(withQuery(get("/api/genres"), "q", "x").with(user(viewer))).andReturn();
    assertThat(invalid.getResponse().getStatus()).isEqualTo(400);
  }

  private JsonNode list(String... query) throws Exception {
    return getJson("/api/works", query);
  }

  private JsonNode getJson(String path, String... query) throws Exception {
    var result = mvc.perform(withQuery(get(path), query).with(user(viewer))).andReturn();
    assertThat(result.getResponse().getStatus())
        .as(result.getResponse().getContentAsString())
        .isEqualTo(200);
    assertThat(result.getResponse().getHeader("Cache-Control")).contains("no-store");
    return json.readTree(result.getResponse().getContentAsString());
  }

  private static MockHttpServletRequestBuilder withQuery(
      MockHttpServletRequestBuilder request, String... query) {
    for (int i = 0; i < query.length; i += 2) {
      request.param(query[i], query[i + 1]);
    }
    return request;
  }

  private static List<Long> ids(JsonNode page) {
    return StreamSupport.stream(page.get("items").spliterator(), false)
        .map(item -> item.get("id").asLong())
        .toList();
  }

  private static List<String> names(JsonNode page) {
    return StreamSupport.stream(page.get("items").spliterator(), false)
        .map(item -> item.get("name").asString())
        .toList();
  }

  private long insertGenre(String name) {
    return new SimpleJdbcInsert(jdbc)
        .withTableName("genres")
        .usingGeneratedKeyColumns("id")
        .executeAndReturnKey(Map.of("name", name))
        .longValue();
  }

  private long insertWork(
      String title, String kind, String status, Object releaseDate, String posterKey) {
    Map<String, Object> row = new HashMap<>();
    row.put("kind", kind);
    row.put("title", title);
    row.put("synopsis", title + " 소개");
    row.put("poster_key", posterKey);
    row.put("release_date", releaseDate.toString());
    row.put("status", status);
    return new SimpleJdbcInsert(jdbc)
        .withTableName("works")
        .usingColumns("kind", "title", "synopsis", "poster_key", "release_date", "status")
        .usingGeneratedKeyColumns("id")
        .executeAndReturnKey(row)
        .longValue();
  }

  private void link(long workId, long genreId) {
    jdbc.update("INSERT INTO work_genres (work_id, genre_id) VALUES (?, ?)", workId, genreId);
  }
}
