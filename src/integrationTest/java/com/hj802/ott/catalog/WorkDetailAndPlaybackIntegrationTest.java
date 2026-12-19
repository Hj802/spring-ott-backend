package com.hj802.ott.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.hj802.ott.support.CatalogFixture;
import com.hj802.ott.support.MySqlIntegrationTest;
import jakarta.persistence.EntityManagerFactory;
import java.net.URI;
import java.util.List;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Work detail, season episodes and playback information on real MySQL: visibility of drafts and
 * archived works, movie/series shapes, ordering, path ID validation and SQL statements per call.
 */
@SpringBootTest
@AutoConfigureMockMvc
class WorkDetailAndPlaybackIntegrationTest extends MySqlIntegrationTest {
  @Autowired private MockMvc mvc;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ObjectMapper json;
  @Autowired private UserDetailsService userDetailsService;
  @Autowired private EntityManagerFactory entityManagerFactory;

  private CatalogFixture fixture;
  private Statistics statistics;
  private UserDetails viewer;
  private long viewerId;
  private long otherId;
  private long drama;
  private long thriller;
  private long movie;
  private long movieVideo;
  private long series;
  private long season1;
  private long season2;
  private long season3;
  private long episode1;
  private long episode2;
  private long draftEpisode;
  private long draftWorkSeason;
  private long draftWorkEpisode;
  private long archivedMovieVideo;

  @BeforeEach
  void prepare() {
    clearTables(jdbc);
    fixture = new CatalogFixture(jdbc);
    statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
    viewerId = fixture.user("viewer");
    otherId = fixture.user("other");
    viewer = userDetailsService.loadUserByUsername("viewer");
    thriller = fixture.genre("스릴러");
    drama = fixture.genre("드라마");

    movie = fixture.work("달빛 영화", "MOVIE", "PUBLISHED", "2026-03-01", "posters/moon.jpg");
    fixture.link(movie, thriller);
    fixture.link(movie, drama);
    movieVideo = fixture.movieVideo(movie, "PUBLISHED", 3000);

    series = fixture.work("별의 시리즈", "SERIES", "PUBLISHED", "2025-05-05");
    season1 = fixture.season(series, 1, "시즌 1");
    // Season 3 is inserted before season 2 so ordering by number is not insertion order.
    season3 = fixture.season(series, 3, "시즌 3");
    season2 = fixture.season(series, 2, "시즌 2");
    episode2 = fixture.episode(series, season1, 2, "PUBLISHED", 1500);
    episode1 = fixture.episode(series, season1, 1, "PUBLISHED", 1400);
    draftEpisode = fixture.episode(series, season1, 3, "DRAFT", 1600);
    fixture.episode(series, season2, 1, "DRAFT", 1200);
    fixture.episode(series, season3, 1, "PUBLISHED", 1300);

    long draftWork = fixture.work("초안 시리즈", "SERIES", "DRAFT", "2026-01-01");
    draftWorkSeason = fixture.season(draftWork, 1, "시즌 1");
    draftWorkEpisode = fixture.episode(draftWork, draftWorkSeason, 1, "PUBLISHED", 1000);

    long archivedMovie = fixture.work("보관 영화", "MOVIE", "ARCHIVED", "2020-01-01");
    archivedMovieVideo = fixture.movieVideo(archivedMovie, "PUBLISHED", 2000);
  }

  @Test
  void returnsAMovieDetailWithItsMainVideoAndNoSeasons() throws Exception {
    statistics.clear();
    JsonNode detail = getOk("/api/works/" + movie);
    // Work, genres and movie video.
    assertThat(statistics.getPrepareStatementCount()).isEqualTo(3);
    assertThat(detail.propertyNames())
        .containsExactlyInAnyOrder(
            "id",
            "title",
            "kind",
            "synopsis",
            "posterUrl",
            "releaseDate",
            "genres",
            "seasons",
            "movieVideo");
    assertThat(detail.get("kind").asString()).isEqualTo("MOVIE");
    assertThat(detail.get("synopsis").asString()).isEqualTo("달빛 영화 소개");
    assertThat(detail.get("releaseDate").asString()).isEqualTo("2026-03-01");
    assertThat(detail.get("posterUrl").asString()).isEqualTo("/media/posters/posters/moon.jpg");
    assertThat(names(detail.get("genres"))).containsExactly("드라마", "스릴러");
    assertThat(detail.get("seasons").isEmpty()).isTrue();
    assertThat(detail.get("movieVideo").get("id").asLong()).isEqualTo(movieVideo);
    assertThat(detail.get("movieVideo").get("durationSeconds").asInt()).isEqualTo(3000);
  }

  @Test
  void returnsASeriesDetailWithOnlySeasonsThatHavePublishedEpisodes() throws Exception {
    statistics.clear();
    JsonNode detail = getOk("/api/works/" + series);
    // Work, genres and seasons; episodes are fetched per season by another API.
    assertThat(statistics.getPrepareStatementCount()).isEqualTo(3);
    assertThat(detail.get("genres").isEmpty()).isTrue();
    assertThat(ids(detail.get("seasons"))).containsExactly(season1, season3);
    assertThat(detail.get("seasons").get(1).get("seasonNumber").asInt()).isEqualTo(3);
    assertThat(detail.get("seasons").get(1).get("title").asString()).isEqualTo("시즌 3");
    assertThat(detail.has("movieVideo")).isTrue();
    assertThat(detail.get("movieVideo").isNull()).isTrue();
    assertThat(detail.get("posterUrl").asString()).isEqualTo("/images/default-poster.jpg");
  }

  @Test
  void hidesDraftArchivedAndMissingWorks() throws Exception {
    long draftWork =
        jdbc.queryForObject(
            "SELECT work_id FROM seasons WHERE id = ?", Long.class, draftWorkSeason);
    long archived =
        jdbc.queryForObject(
            "SELECT work_id FROM videos WHERE id = ?", Long.class, archivedMovieVideo);
    for (long id : List.of(draftWork, archived, Long.MAX_VALUE)) {
      MockHttpServletResponse response = call("/api/works/" + id);
      assertThat(response.getStatus()).isEqualTo(404);
      assertThat(code(response)).isEqualTo("NOT_FOUND");
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"0", "-1", "abc", "1.0", "9223372036854775808"})
  void rejectsInvalidPathIds(String id) throws Exception {
    for (String path :
        List.of(
            "/api/works/" + id,
            "/api/seasons/" + id + "/videos",
            "/api/videos/" + id + "/playback")) {
      MockHttpServletResponse response = call(path);
      assertThat(response.getStatus()).as(path).isEqualTo(400);
      assertThat(code(response)).isEqualTo("INVALID_REQUEST");
    }
  }

  @Test
  void rejectsQueryParametersOnDetailAndPlayback() throws Exception {
    assertThat(call("/api/works/" + movie, "include", "all").getStatus()).isEqualTo(400);
    assertThat(call("/api/videos/" + episode1 + "/playback", "x", "1").getStatus()).isEqualTo(400);
  }

  @Test
  void requiresLogin() throws Exception {
    var response = mvc.perform(get("/api/works/{id}", movie)).andReturn().getResponse();
    assertThat(response.getStatus()).isEqualTo(401);
  }

  @Test
  void listsPublishedEpisodesInNumberOrder() throws Exception {
    statistics.clear();
    JsonNode page = getOk("/api/seasons/" + season1 + "/videos");
    // Season visibility check and the episode page.
    assertThat(statistics.getPrepareStatementCount()).isEqualTo(2);
    assertThat(ids(page.get("items"))).containsExactly(episode1, episode2);
    JsonNode first = page.get("items").get(0);
    assertThat(first.propertyNames())
        .containsExactlyInAnyOrder("id", "episodeNumber", "title", "durationSeconds");
    assertThat(first.get("episodeNumber").asInt()).isEqualTo(1);
    assertThat(first.get("durationSeconds").asInt()).isEqualTo(1400);
    assertThat(page.get("hasNext").asBoolean()).isFalse();

    JsonNode limited = getOk("/api/seasons/" + season1 + "/videos", "size", "1");
    assertThat(ids(limited.get("items"))).containsExactly(episode1);
    assertThat(limited.get("hasNext").asBoolean()).isTrue();
  }

  @Test
  void returnsAnEmptyPageForAPublicSeasonWithoutPublishedEpisodes() throws Exception {
    JsonNode page = getOk("/api/seasons/" + season2 + "/videos");
    assertThat(page.get("items").isEmpty()).isTrue();
    assertThat(page.get("hasNext").asBoolean()).isFalse();
  }

  @Test
  void hidesSeasonsOfNonPublicWorksAndMissingSeasons() throws Exception {
    for (long id : List.of(draftWorkSeason, Long.MAX_VALUE)) {
      MockHttpServletResponse response = call("/api/seasons/" + id + "/videos");
      assertThat(response.getStatus()).isEqualTo(404);
    }
    assertThat(call("/api/seasons/" + season1 + "/videos", "status", "DRAFT").getStatus())
        .isEqualTo(400);
  }

  @Test
  void returnsPlaybackWithTheCallersOwnResumePosition() throws Exception {
    fixture.progress(viewerId, episode1, 720, 3);
    fixture.progress(otherId, episode2, 900, 7);

    statistics.clear();
    JsonNode resumed = getOk("/api/videos/" + episode1 + "/playback");
    // Playable video check and the caller's progress row.
    assertThat(statistics.getPrepareStatementCount()).isEqualTo(2);
    assertThat(resumed.get("videoId").asLong()).isEqualTo(episode1);
    assertThat(resumed.get("durationSeconds").asInt()).isEqualTo(1400);
    assertThat(resumed.get("playbackUrl").asString()).isEqualTo("/media/videos/" + episode1);
    assertThat(resumed.get("resume").get("positionSeconds").asInt()).isEqualTo(720);
    assertThat(resumed.get("resume").get("version").asLong()).isEqualTo(3);

    // Another user's record on episode 2 is not visible to the viewer.
    JsonNode fresh = getOk("/api/videos/" + episode2 + "/playback");
    assertThat(fresh.get("resume").get("positionSeconds").asInt()).isZero();
    assertThat(fresh.get("resume").get("version").isNull()).isTrue();

    JsonNode movieStart = getOk("/api/videos/" + movieVideo + "/playback");
    assertThat(movieStart.get("durationSeconds").asInt()).isEqualTo(3000);

    // Reading playback information changes nothing.
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM watch_progress WHERE user_id = ?", Integer.class, viewerId))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT version FROM watch_progress WHERE user_id = ? AND video_id = ?",
                Long.class,
                viewerId,
                episode1))
        .isEqualTo(3);
  }

  @Test
  void refusesPlaybackUnlessBothVideoAndWorkArePublished() throws Exception {
    for (long id : List.of(draftEpisode, draftWorkEpisode, archivedMovieVideo, Long.MAX_VALUE)) {
      MockHttpServletResponse response = call("/api/videos/" + id + "/playback");
      assertThat(response.getStatus()).as("video " + id).isEqualTo(404);
      assertThat(code(response)).isEqualTo("NOT_FOUND");
    }
  }

  private MockHttpServletResponse call(String path, String... query) throws Exception {
    MockHttpServletRequestBuilder request = get(URI.create(path)).with(user(viewer));
    for (int i = 0; i < query.length; i += 2) {
      request.param(query[i], query[i + 1]);
    }
    return mvc.perform(request).andReturn().getResponse();
  }

  private JsonNode getOk(String path, String... query) throws Exception {
    MockHttpServletResponse response = call(path, query);
    assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(200);
    return json.readTree(response.getContentAsString());
  }

  private String code(MockHttpServletResponse response) throws Exception {
    return json.readTree(response.getContentAsString()).get("code").asString();
  }

  private static List<Long> ids(JsonNode array) {
    return StreamSupport.stream(array.spliterator(), false)
        .map(item -> item.get("id").asLong())
        .toList();
  }

  private static List<String> names(JsonNode array) {
    return StreamSupport.stream(array.spliterator(), false)
        .map(item -> item.get("name").asString())
        .toList();
  }
}
