package com.hj802.ott.progress;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.hj802.ott.support.CatalogFixture;
import com.hj802.ott.support.MySqlIntegrationTest;
import jakarta.persistence.EntityManagerFactory;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Watch progress contract on real MySQL: first INSERT, conditional UPDATE by expected version, 409
 * with the latest record, concurrent saves, strict body checks and the recent list.
 */
@SpringBootTest
@AutoConfigureMockMvc
class WatchProgressIntegrationTest extends MySqlIntegrationTest {
  @Autowired private MockMvc mvc;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ObjectMapper json;
  @Autowired private UserDetailsService userDetailsService;
  @Autowired private EntityManagerFactory entityManagerFactory;

  private CatalogFixture fixture;
  private UserDetails viewer;
  private long viewerId;
  private long otherId;
  private long series;
  private long season;
  private long episode1;
  private long episode2;
  private long movie;
  private long movieVideo;
  private long draftEpisode;
  private long archivedWorkVideo;

  @BeforeEach
  void prepare() {
    clearTables(jdbc);
    fixture = new CatalogFixture(jdbc);
    viewerId = fixture.user("viewer");
    otherId = fixture.user("other");
    viewer = userDetailsService.loadUserByUsername("viewer");
    series = fixture.work("별의 시리즈", "SERIES", "PUBLISHED", "2025-05-05", "posters/star.jpg");
    season = fixture.season(series, 2, "시즌 2");
    episode1 = fixture.episode(series, season, 1, "PUBLISHED", 3000);
    episode2 = fixture.episode(series, season, 2, "PUBLISHED", 3100);
    draftEpisode = fixture.episode(series, season, 3, "DRAFT", 3200);
    movie = fixture.work("달빛 영화", "MOVIE", "PUBLISHED", "2026-03-01");
    movieVideo = fixture.movieVideo(movie, "PUBLISHED", 6000);
    long archived = fixture.work("보관 영화", "MOVIE", "ARCHIVED", "2020-01-01");
    archivedWorkVideo = fixture.movieVideo(archived, "PUBLISHED", 2000);
  }

  @Test
  void createsThenAdvancesTheVersionOnEachAcceptedSave() throws Exception {
    JsonNode first = ok(save(episode1, 725, null));
    assertThat(first.propertyNames())
        .containsExactlyInAnyOrder("videoId", "positionSeconds", "version");
    assertThat(first.get("videoId").asLong()).isEqualTo(episode1);
    assertThat(first.get("positionSeconds").asInt()).isEqualTo(725);
    assertThat(first.get("version").asLong()).isZero();

    assertThat(ok(save(episode1, 730, 0L)).get("version").asLong()).isEqualTo(1);
    // Seeking backwards stores the smaller position; the latest accepted position wins.
    JsonNode back = ok(save(episode1, 100, 1L));
    assertThat(back.get("version").asLong()).isEqualTo(2);
    assertThat(stored(viewerId, episode1)).containsEntry("position_seconds", 100);
    assertThat(stored(viewerId, episode1)).containsEntry("version", 2L);
    // Exactly the video length is allowed.
    assertThat(ok(save(episode1, 3000, 2L)).get("positionSeconds").asInt()).isEqualTo(3000);
  }

  @Test
  void rejectsAStaleVersionAndReturnsTheLatestRecord() throws Exception {
    ok(save(episode1, 725, null));
    ok(save(episode1, 800, 0L));

    MockHttpServletResponse stale = save(episode1, 900, 0L);
    assertThat(stale.getStatus()).isEqualTo(409);
    JsonNode body = body(stale);
    assertThat(body.get("code").asString()).isEqualTo("PROGRESS_CONFLICT");
    assertThat(body.get("current").get("videoId").asLong()).isEqualTo(episode1);
    assertThat(body.get("current").get("positionSeconds").asInt()).isEqualTo(800);
    assertThat(body.get("current").get("version").asLong()).isEqualTo(1);
    assertThat(stored(viewerId, episode1)).containsEntry("position_seconds", 800);

    // Resending the same request after a lost response is not applied twice.
    MockHttpServletResponse resent = save(episode1, 800, 0L);
    assertThat(resent.getStatus()).isEqualTo(409);
    assertThat(stored(viewerId, episode1)).containsEntry("version", 1L);
  }

  @Test
  void rejectsASecondFirstSaveAndAnUpdateWithoutRecord() throws Exception {
    ok(save(episode1, 725, null));
    MockHttpServletResponse again = save(episode1, 10, null);
    assertThat(again.getStatus()).isEqualTo(409);
    assertThat(body(again).get("current").get("version").asLong()).isZero();

    MockHttpServletResponse missing = save(episode2, 10, 4L);
    assertThat(missing.getStatus()).isEqualTo(409);
    assertThat(body(missing).get("code").asString()).isEqualTo("PROGRESS_CONFLICT");
    assertThat(body(missing).get("current").isNull()).isTrue();
    assertThat(stored(viewerId, episode2)).isEmpty();
  }

  @Test
  void letsExactlyOneOfConcurrentSavesWithTheSameVersionWin() throws Exception {
    ok(save(episode1, 1, null));
    List<MockHttpServletResponse> responses = concurrently(10, i -> save(episode1, 100 + i, 0L));
    assertThat(responses).filteredOn(r -> r.getStatus() == 200).hasSize(1);
    List<MockHttpServletResponse> conflicts =
        responses.stream().filter(r -> r.getStatus() == 409).toList();
    assertThat(conflicts).hasSize(9);
    // Every loser is told the winner's committed state, not a stale snapshot.
    for (MockHttpServletResponse conflict : conflicts) {
      assertThat(body(conflict).get("current").get("version").asLong()).isEqualTo(1);
    }
    assertThat(stored(viewerId, episode1)).containsEntry("version", 1L);
  }

  @Test
  void letsExactlyOneOfConcurrentFirstSavesWin() throws Exception {
    List<MockHttpServletResponse> responses = concurrently(10, i -> save(episode2, 100 + i, null));
    assertThat(responses).filteredOn(r -> r.getStatus() == 200).hasSize(1);
    List<MockHttpServletResponse> conflicts =
        responses.stream().filter(r -> r.getStatus() == 409).toList();
    assertThat(conflicts).hasSize(9);
    for (MockHttpServletResponse conflict : conflicts) {
      assertThat(body(conflict).get("current").get("version").asLong()).isZero();
    }
    assertThat(stored(viewerId, episode2)).containsEntry("version", 0L);
  }

  @Test
  void keepsEachUsersRecordSeparate() throws Exception {
    fixture.progress(otherId, episode1, 50, 7);
    ok(save(episode1, 725, null));
    assertThat(stored(otherId, episode1)).containsEntry("version", 7L);
    assertThat(stored(otherId, episode1)).containsEntry("position_seconds", 50);
    assertThat(stored(viewerId, episode1)).containsEntry("version", 0L);
  }

  @Test
  void refusesHiddenOrMissingVideosAndPositionsPastTheEnd() throws Exception {
    for (long id : List.of(draftEpisode, archivedWorkVideo, Long.MAX_VALUE)) {
      assertThat(save(id, 1, null).getStatus()).as("video " + id).isEqualTo(404);
    }
    MockHttpServletResponse tooFar = save(episode1, 3001, null);
    assertThat(tooFar.getStatus()).isEqualTo(400);
    assertThat(body(tooFar).get("errors").get(0).get("field").asString())
        .isEqualTo("positionSeconds");
    assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM watch_progress", Integer.class)).isZero();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"expectedVersion\":null}",
        "{\"positionSeconds\":10}",
        "{\"positionSeconds\":null,\"expectedVersion\":null}",
        "{\"positionSeconds\":\"10\",\"expectedVersion\":null}",
        "{\"positionSeconds\":10.5,\"expectedVersion\":null}",
        "{\"positionSeconds\":-1,\"expectedVersion\":null}",
        "{\"positionSeconds\":2147483648,\"expectedVersion\":null}",
        "{\"positionSeconds\":10,\"expectedVersion\":-1}",
        "{\"positionSeconds\":10,\"expectedVersion\":\"0\"}",
        "{\"positionSeconds\":10,\"expectedVersion\":9223372036854775808}",
        "{\"positionSeconds\":10,\"expectedVersion\":null,\"userId\":2}",
        "{\"positionSeconds\":10,\"positionSeconds\":20,\"expectedVersion\":null}",
        "[10, null]",
        "{\"positionSeconds\":10,"
      })
  void rejectsMalformedSaveBodies(String body) throws Exception {
    MockHttpServletResponse response = saveRaw(episode1, body, MediaType.APPLICATION_JSON);
    assertThat(response.getStatus()).as(body).isEqualTo(400);
    assertThat(body(response).get("code").asString()).isEqualTo("INVALID_REQUEST");
    assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM watch_progress", Integer.class)).isZero();
  }

  @Test
  void requiresJsonCsrfAndLogin() throws Exception {
    String body = "{\"positionSeconds\":10,\"expectedVersion\":null}";
    assertThat(saveRaw(episode1, body, MediaType.TEXT_PLAIN).getStatus()).isEqualTo(415);
    var noCsrf =
        mvc.perform(
                put("/api/me/watch-progress/{id}", episode1)
                    .with(user(viewer))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body))
            .andReturn()
            .getResponse();
    assertThat(noCsrf.getStatus()).isEqualTo(403);
    assertThat(body(noCsrf).get("code").asString()).isEqualTo("CSRF_INVALID");
    var anonymous =
        mvc.perform(
                put("/api/me/watch-progress/{id}", episode1)
                    .with(csrf().asHeader())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body))
            .andReturn()
            .getResponse();
    assertThat(anonymous.getStatus()).isEqualTo(401);
    assertThat(saveRaw(0, body, MediaType.APPLICATION_JSON).getStatus()).isEqualTo(400);
  }

  @Test
  void listsTheMostRecentVisibleVideosNewestFirst() throws Exception {
    fixture.progressAt(viewerId, movieVideo, 1200, 4, "2026-10-30 10:00:00");
    fixture.progressAt(viewerId, episode1, 3000, 2, "2026-10-30 11:00:00");
    // Same time as episode1: the larger video ID comes first.
    fixture.progressAt(viewerId, episode2, 300, 0, "2026-10-30 11:00:00");
    // Newer but hidden records must not take places in the list.
    fixture.progressAt(viewerId, draftEpisode, 10, 0, "2026-10-30 12:00:00");
    fixture.progressAt(viewerId, archivedWorkVideo, 10, 0, "2026-10-30 12:00:00");
    fixture.progressAt(otherId, episode1, 99, 0, "2026-10-30 13:00:00");

    Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
    statistics.clear();
    JsonNode recent = getOk("/api/me/watch-progress");
    assertThat(statistics.getPrepareStatementCount()).isEqualTo(1);
    assertThat(recent.propertyNames()).containsExactly("items");
    assertThat(videoIds(recent)).containsExactly(episode2, episode1, movieVideo);

    JsonNode episode = recent.get("items").get(1);
    assertThat(episode.propertyNames())
        .containsExactlyInAnyOrder(
            "videoId",
            "workId",
            "workTitle",
            "posterUrl",
            "videoTitle",
            "seasonNumber",
            "episodeNumber",
            "positionSeconds",
            "durationSeconds");
    assertThat(episode.get("workId").asLong()).isEqualTo(series);
    assertThat(episode.get("workTitle").asString()).isEqualTo("별의 시리즈");
    assertThat(episode.get("posterUrl").asString()).isEqualTo("/media/posters/posters/star.jpg");
    assertThat(episode.get("videoTitle").asString()).isEqualTo("1화");
    assertThat(episode.get("seasonNumber").asInt()).isEqualTo(2);
    assertThat(episode.get("episodeNumber").asInt()).isEqualTo(1);
    // A finished video stays in the list.
    assertThat(episode.get("positionSeconds").asInt()).isEqualTo(3000);
    assertThat(episode.get("durationSeconds").asInt()).isEqualTo(3000);

    JsonNode movieItem = recent.get("items").get(2);
    assertThat(movieItem.get("seasonNumber").isNull()).isTrue();
    assertThat(movieItem.get("episodeNumber").isNull()).isTrue();

    assertThat(stored(viewerId, episode1)).containsEntry("version", 2L);
    var withQuery =
        mvc.perform(get("/api/me/watch-progress").param("size", "5").with(user(viewer)))
            .andReturn()
            .getResponse();
    assertThat(withQuery.getStatus()).isEqualTo(400);
  }

  @Test
  void limitsTheRecentListToTwentyItems() throws Exception {
    long work = fixture.work("긴 시리즈", "SERIES", "PUBLISHED", "2024-01-01");
    long longSeason = fixture.season(work, 1, "시즌 1");
    List<Long> expected = new ArrayList<>();
    for (int i = 1; i <= 25; i++) {
      long video = fixture.episode(work, longSeason, i, "PUBLISHED", 1000);
      fixture.progressAt(viewerId, video, i, 0, String.format("2026-10-%02d 09:00:00", i));
      expected.add(0, video);
    }
    assertThat(videoIds(getOk("/api/me/watch-progress")))
        .containsExactlyElementsOf(expected.subList(0, 20));
  }

  private MockHttpServletResponse save(long videoId, int position, Long expectedVersion)
      throws Exception {
    String body =
        "{\"positionSeconds\":" + position + ",\"expectedVersion\":" + expectedVersion + "}";
    return saveRaw(videoId, body, MediaType.APPLICATION_JSON);
  }

  private MockHttpServletResponse saveRaw(long videoId, String body, MediaType type)
      throws Exception {
    return mvc.perform(
            put(URI.create("/api/me/watch-progress/" + videoId))
                .with(user(viewer))
                .with(csrf().asHeader())
                .contentType(type)
                .content(body))
        .andReturn()
        .getResponse();
  }

  private JsonNode ok(MockHttpServletResponse response) throws Exception {
    assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(200);
    return body(response);
  }

  private JsonNode getOk(String path) throws Exception {
    return ok(mvc.perform(get(path).with(user(viewer))).andReturn().getResponse());
  }

  private JsonNode body(MockHttpServletResponse response) throws Exception {
    return json.readTree(response.getContentAsString());
  }

  private Map<String, Object> stored(long userId, long videoId) {
    List<Map<String, Object>> rows =
        jdbc.queryForList(
            "SELECT position_seconds, version FROM watch_progress"
                + " WHERE user_id = ? AND video_id = ?",
            userId,
            videoId);
    return rows.isEmpty() ? Map.of() : rows.getFirst();
  }

  private static List<Long> videoIds(JsonNode recent) {
    return StreamSupport.stream(recent.get("items").spliterator(), false)
        .map(item -> item.get("videoId").asLong())
        .toList();
  }

  /** Starts all requests at the same moment and returns their responses. */
  private static List<MockHttpServletResponse> concurrently(int count, IndexedRequest request)
      throws Exception {
    ExecutorService pool = Executors.newFixedThreadPool(count);
    CountDownLatch start = new CountDownLatch(1);
    try {
      List<Future<MockHttpServletResponse>> futures = new ArrayList<>();
      for (int i = 0; i < count; i++) {
        int index = i;
        Callable<MockHttpServletResponse> task =
            () -> {
              start.await();
              return request.send(index);
            };
        futures.add(pool.submit(task));
      }
      start.countDown();
      List<MockHttpServletResponse> responses = new ArrayList<>();
      for (Future<MockHttpServletResponse> future : futures) {
        responses.add(future.get());
      }
      return responses;
    } finally {
      pool.shutdownNow();
    }
  }

  @FunctionalInterface
  private interface IndexedRequest {
    MockHttpServletResponse send(int index) throws Exception;
  }
}
