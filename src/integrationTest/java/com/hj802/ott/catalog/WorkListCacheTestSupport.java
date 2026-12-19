package com.hj802.ott.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.hj802.ott.support.MySqlIntegrationTest;
import jakarta.persistence.EntityManagerFactory;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.SimpleJdbcInsert;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Shared fixtures only. Each concrete test has its own Redis and dynamic property source. */
@SpringBootTest(properties = "spring.cache.type=redis")
@AutoConfigureMockMvc
abstract class WorkListCacheTestSupport extends MySqlIntegrationTest {
  static final String FIRST_PAGE_KEY = "workList::gnull:ynull:knull:p0:s20";
  static final String MOVIE_KEY = "workList::gnull:ynull:kMOVIE:p0:s20";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired private ObjectMapper json;
  @Autowired UserDetailsService userDetailsService;
  @Autowired private EntityManagerFactory entityManagerFactory;
  @Autowired StringRedisTemplate redis;

  Statistics statistics;
  private UserDetails viewer;
  long older;
  long newest;

  static GenericContainer<?> startRedis() {
    GenericContainer<?> container =
        new GenericContainer<>(DockerImageName.parse(imagePin("REDIS_IMAGE")))
            .withExposedPorts(6379);
    container.start();
    return container;
  }

  static void registerRedis(DynamicPropertyRegistry registry, GenericContainer<?> container) {
    registry.add("spring.data.redis.host", container::getHost);
    registry.add("spring.data.redis.port", () -> container.getMappedPort(6379));
  }

  void prepareCatalog(GenericContainer<?> container) throws Exception {
    var flush = container.execInContainer("redis-cli", "FLUSHDB", "SYNC");
    assertThat(flush.getExitCode()).as("FLUSHDB: %s", flush.getStderr()).isZero();
    assertThat(flush.getStdout().trim()).as("FLUSHDB SYNC").isEqualTo("OK");
    assertThat(redis.keys("workList::*")).as("Initial work list cache").isEmpty();
    clearTables(jdbc);
    statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
    jdbc.update(
        "INSERT INTO users (username, password_hash) VALUES ('viewer', 'unused-test-hash')");
    viewer = userDetailsService.loadUserByUsername("viewer");
    older = insertWork("달의 연인", "SERIES", "PUBLISHED", "2025-01-01");
    newest = insertWork("별의 노래", "MOVIE", "PUBLISHED", "2026-01-01");
  }

  void awaitCacheEntry(String key) {
    // A cache put can complete after the HTTP response. Retrying the API would hide a miss.
    await()
        .alias("Redis entry " + key)
        .pollDelay(Duration.ZERO)
        .pollInterval(Duration.ofMillis(20))
        .atMost(Duration.ofSeconds(2))
        .untilAsserted(() -> assertThat(redis.hasKey(key)).isTrue());
  }

  String verifyCacheHit(String key, String... query) throws Exception {
    statistics.clear();
    String first = listBody(query);
    assertThat(statistics.getPrepareStatementCount()).as("Cold query %s", key).isEqualTo(1);
    awaitCacheEntry(key);
    statistics.clear();
    String second = listBody(query);
    assertThat(statistics.getPrepareStatementCount()).as("Cached query %s", key).isZero();
    assertThat(statistics.getConnectCount()).as("Cached connection %s", key).isZero();
    assertThat(second).isEqualTo(first);
    return second;
  }

  String listBody(String... query) throws Exception {
    MockHttpServletRequestBuilder request = get("/api/works").with(user(viewer));
    for (int i = 0; i < query.length; i += 2) {
      request.param(query[i], query[i + 1]);
    }
    var response = mvc.perform(request).andReturn().getResponse();
    assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(200);
    return response.getContentAsString();
  }

  List<Long> ids(String body) {
    JsonNode page = json.readTree(body);
    return StreamSupport.stream(page.get("items").spliterator(), false)
        .map(item -> item.get("id").asLong())
        .toList();
  }

  long insertWork(String title, String kind, String status, String releaseDate) {
    Map<String, Object> row = new HashMap<>();
    row.put("kind", kind);
    row.put("title", title);
    row.put("synopsis", title + " 소개");
    row.put("release_date", releaseDate);
    row.put("status", status);
    return new SimpleJdbcInsert(jdbc)
        .withTableName("works")
        .usingColumns("kind", "title", "synopsis", "release_date", "status")
        .usingGeneratedKeyColumns("id")
        .executeAndReturnKey(row)
        .longValue();
  }
}
