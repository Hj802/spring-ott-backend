package com.hj802.ott.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.hj802.ott.support.AdminRequests;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.simple.SimpleJdbcInsert;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;

/** Cache eligibility, database access on hits and eviction after admin commits. */
class WorkListCacheIntegrationTest extends WorkListCacheTestSupport {
  private static final GenericContainer<?> REDIS = startRedis();

  @DynamicPropertySource
  static void redisProperties(DynamicPropertyRegistry registry) {
    registerRedis(registry, REDIS);
  }

  private long genre;
  private long draft;
  private AdminRequests admin;

  @BeforeEach
  void prepare() throws Exception {
    prepareCatalog(REDIS);
    jdbc.update(
        "INSERT INTO users (username, password_hash, role) VALUES ('admin', 'unused-test-hash', 'ADMIN')");
    admin = new AdminRequests(mvc, userDetailsService.loadUserByUsername("admin"));
    genre =
        new SimpleJdbcInsert(jdbc)
            .withTableName("genres")
            .usingGeneratedKeyColumns("id")
            .executeAndReturnKey(Map.of("name", "드라마"))
            .longValue();
    draft = insertWork("초안", "MOVIE", "DRAFT", "2026-06-01");
    jdbc.update("INSERT INTO work_genres (work_id, genre_id) VALUES (?, ?)", older, genre);
  }

  private String genreKey() {
    return "workList::g" + genre + ":ynull:knull:p0:s20";
  }

  @Test
  void servesARepeatedFirstPageFromRedisWithoutTouchingTheDatabase() throws Exception {
    assertThat(ids(verifyCacheHit(FIRST_PAGE_KEY))).containsExactly(newest, older);
    Long ttl = redis.getExpire(FIRST_PAGE_KEY, TimeUnit.SECONDS);
    assertThat(ttl).isBetween(1L, 60L);
    String stored = redis.opsForValue().get(FIRST_PAGE_KEY);
    assertThat(stored).contains("\"items\"", "\"hasNext\"").doesNotContain("@class", "viewer");
  }

  @Test
  void keepsAStalePageUntilTheEntryIsRemoved() throws Exception {
    assertThat(ids(listBody())).containsExactly(newest, older);
    awaitCacheEntry(FIRST_PAGE_KEY);
    long added = insertWork("새 작품", "MOVIE", "PUBLISHED", "2026-12-31");
    assertThat(ids(listBody())).doesNotContain(added);
    assertThat(redis.delete(FIRST_PAGE_KEY)).isTrue();
    assertThat(ids(listBody())).first().isEqualTo(added);
    awaitCacheEntry(FIRST_PAGE_KEY);
  }

  @Test
  void cachesFilterPagesSeparatelyButNotTitleSearchesOrDeepPages() throws Exception {
    assertThat(ids(verifyCacheHit(genreKey(), "genreId", String.valueOf(genre))))
        .containsExactly(older);
    assertThat(ids(verifyCacheHit(MOVIE_KEY, "kind", "MOVIE"))).containsExactly(newest);

    for (String[] query : List.of(new String[] {"q", "달"}, new String[] {"page", "5"})) {
      statistics.clear();
      listBody(query);
      listBody(query);
      assertThat(statistics.getPrepareStatementCount()).as(query[0]).isEqualTo(2);
    }
    assertThat(redis.keys("workList::*")).containsExactlyInAnyOrder(genreKey(), MOVIE_KEY);
  }

  @Test
  void clearsTheCacheWhenAnAdminChangesAListedWork() throws Exception {
    listBody();
    awaitCacheEntry(FIRST_PAGE_KEY);
    MockHttpServletResponse response =
        admin.send(HttpMethod.PATCH, "/api/admin/works/" + newest, "{\"title\":\"바뀐 노래\"}");
    assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(200);
    // invalidate() must be visible immediately after the admin commit.
    assertThat(redis.keys("workList::*")).isEmpty();
    assertThat(listBody()).contains("바뀐 노래");
    awaitCacheEntry(FIRST_PAGE_KEY);
  }

  @Test
  void keepsTheCacheWhenOnlyAnUnlistedWorkChanges() throws Exception {
    listBody();
    awaitCacheEntry(FIRST_PAGE_KEY);
    MockHttpServletResponse response =
        admin.send(HttpMethod.PATCH, "/api/admin/works/" + draft, "{\"title\":\"초안 수정\"}");
    assertThat(response.getStatus()).isEqualTo(200);
    assertThat(redis.hasKey(FIRST_PAGE_KEY)).isTrue();
  }

  @Test
  void showsANewGenreLinkOfAListedWorkAtOnce() throws Exception {
    String id = String.valueOf(genre);
    assertThat(ids(listBody("genreId", id))).containsExactly(older);
    awaitCacheEntry(genreKey());
    MockHttpServletResponse response =
        admin.send(
            HttpMethod.PUT,
            "/api/admin/works/" + newest + "/genres",
            "{\"genreIds\":[" + genre + "]}");
    assertThat(response.getStatus()).isEqualTo(204);
    assertThat(redis.hasKey(genreKey())).isFalse();
    assertThat(ids(listBody("genreId", id))).containsExactly(newest, older);
    awaitCacheEntry(genreKey());
  }
}
