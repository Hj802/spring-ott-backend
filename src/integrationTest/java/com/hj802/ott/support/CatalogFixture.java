package com.hj802.ott.support;

import java.util.HashMap;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.SimpleJdbcInsert;

/** Direct inserts for test data; values follow the DB constraints, not the admin API rules. */
public final class CatalogFixture {
  private final JdbcTemplate jdbc;

  public CatalogFixture(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public long user(String username) {
    return insert("users", Map.of("username", username, "password_hash", "unused-test-hash"));
  }

  /** Admin accounts are prepared by an operator procedure, never through sign-up. */
  public long admin(String username) {
    return insert(
        "users",
        Map.of("username", username, "password_hash", "unused-test-hash", "role", "ADMIN"));
  }

  public long genre(String name) {
    return insert("genres", Map.of("name", name));
  }

  public long work(String title, String kind, String status, String releaseDate) {
    return work(title, kind, status, releaseDate, null);
  }

  public long work(String title, String kind, String status, String releaseDate, String posterKey) {
    Map<String, Object> row = new HashMap<>();
    row.put("kind", kind);
    row.put("title", title);
    row.put("synopsis", title + " 소개");
    row.put("poster_key", posterKey);
    row.put("release_date", releaseDate);
    row.put("status", status);
    return insert("works", row);
  }

  public void link(long workId, long genreId) {
    jdbc.update("INSERT INTO work_genres (work_id, genre_id) VALUES (?, ?)", workId, genreId);
  }

  public long season(long workId, int number, String title) {
    return insert("seasons", Map.of("work_id", workId, "season_number", number, "title", title));
  }

  public long movieVideo(long workId, String status, int durationSeconds) {
    Map<String, Object> row = new HashMap<>();
    row.put("work_id", workId);
    row.put("title", "본편");
    row.put("duration_seconds", durationSeconds);
    row.put("storage_key", "videos/" + workId + ".mp4");
    row.put("status", status);
    return insert("videos", row);
  }

  public long episode(long workId, long seasonId, int number, String status, int durationSeconds) {
    Map<String, Object> row = new HashMap<>();
    row.put("work_id", workId);
    row.put("season_id", seasonId);
    row.put("episode_number", number);
    row.put("title", number + "화");
    row.put("duration_seconds", durationSeconds);
    row.put("storage_key", "videos/" + seasonId + "/" + number + ".mp4");
    row.put("status", status);
    return insert("videos", row);
  }

  public void progress(long userId, long videoId, int positionSeconds, long version) {
    jdbc.update(
        "INSERT INTO watch_progress (user_id, video_id, position_seconds, last_watched_at, version)"
            + " VALUES (?, ?, ?, CURRENT_TIMESTAMP(6), ?)",
        userId,
        videoId,
        positionSeconds,
        version);
  }

  /** Progress with an explicit UTC acceptance time, e.g. "2026-10-30 12:00:00.000001". */
  public void progressAt(
      long userId, long videoId, int positionSeconds, long version, String lastWatchedAt) {
    jdbc.update(
        "INSERT INTO watch_progress (user_id, video_id, position_seconds, last_watched_at, version)"
            + " VALUES (?, ?, ?, ?, ?)",
        userId,
        videoId,
        positionSeconds,
        lastWatchedAt,
        version);
  }

  private long insert(String table, Map<String, Object> row) {
    return new SimpleJdbcInsert(jdbc)
        .withTableName(table)
        .usingColumns(row.keySet().toArray(String[]::new))
        .usingGeneratedKeyColumns("id")
        .executeAndReturnKey(row)
        .longValue();
  }
}
