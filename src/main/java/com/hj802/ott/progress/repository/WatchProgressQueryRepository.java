package com.hj802.ott.progress.repository;

import static com.hj802.ott.catalog.entity.QSeason.season;
import static com.hj802.ott.catalog.entity.QVideo.video;
import static com.hj802.ott.catalog.entity.QWork.work;
import static com.hj802.ott.progress.entity.QWatchProgress.watchProgress;

import com.hj802.ott.catalog.entity.PublicationStatus;
import com.hj802.ott.progress.dto.ProgressResponse;
import com.hj802.ott.progress.dto.ResumeResponse;
import com.querydsl.core.types.Projections;
import com.querydsl.jpa.impl.JPAQueryFactory;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class WatchProgressQueryRepository {
  private final JPAQueryFactory queryFactory;
  private final EntityManager entityManager;

  public WatchProgressQueryRepository(JPAQueryFactory queryFactory, EntityManager entityManager) {
    this.queryFactory = queryFactory;
    this.entityManager = entityManager;
  }

  /** Primary key lookup of the caller's own record; other users' rows are never selected. */
  public Optional<ResumeResponse> findResume(long userId, long videoId) {
    return Optional.ofNullable(
        queryFactory
            .select(
                Projections.constructor(
                    ResumeResponse.class, watchProgress.positionSeconds, watchProgress.version))
            .from(watchProgress)
            .where(watchProgress.id.userId.eq(userId), watchProgress.id.videoId.eq(videoId))
            .fetchOne());
  }

  public Optional<ProgressResponse> findProgress(long userId, long videoId) {
    return Optional.ofNullable(
        queryFactory
            .select(
                Projections.constructor(
                    ProgressResponse.class,
                    watchProgress.id.videoId,
                    watchProgress.positionSeconds,
                    watchProgress.version))
            .from(watchProgress)
            .where(watchProgress.id.userId.eq(userId), watchProgress.id.videoId.eq(videoId))
            .fetchOne());
  }

  /**
   * First save as a plain INSERT with version 0. If another request created the row first, the
   * primary key rejects this one (duplicate key) instead of silently overwriting it.
   */
  public void insertFirst(long userId, long videoId, int positionSeconds, Instant acceptedAt) {
    entityManager
        .createNativeQuery(
            "INSERT INTO watch_progress"
                + " (user_id, video_id, position_seconds, last_watched_at, version)"
                + " VALUES (?, ?, ?, ?, 0)")
        .setParameter(1, userId)
        .setParameter(2, videoId)
        .setParameter(3, positionSeconds)
        .setParameter(4, acceptedAt)
        .executeUpdate();
  }

  /**
   * Conditional UPDATE: applies only when the stored version still equals the expected one, and
   * increments it in the same statement. Returns the number of updated rows (0 or 1).
   */
  public long updateIfVersion(
      long userId, long videoId, int positionSeconds, Instant acceptedAt, long expectedVersion) {
    return queryFactory
        .update(watchProgress)
        .set(watchProgress.positionSeconds, positionSeconds)
        .set(watchProgress.lastWatchedAt, acceptedAt)
        .set(watchProgress.version, watchProgress.version.add(1L))
        .where(
            watchProgress.id.userId.eq(userId),
            watchProgress.id.videoId.eq(videoId),
            watchProgress.version.eq(expectedVersion))
        .execute();
  }

  public record RecentRow(
      Long videoId,
      Long workId,
      String workTitle,
      String posterKey,
      String videoTitle,
      Short seasonNumber,
      Short episodeNumber,
      Integer positionSeconds,
      Integer durationSeconds) {}

  /**
   * The caller's most recent records. Visibility is filtered before ORDER BY and LIMIT, so hidden
   * works or videos do not shrink the list below the limit.
   */
  public List<RecentRow> findRecent(long userId, int limit) {
    return queryFactory
        .select(
            Projections.constructor(
                RecentRow.class,
                watchProgress.id.videoId,
                video.workId,
                work.title,
                work.posterKey,
                video.title,
                season.seasonNumber,
                video.episodeNumber,
                watchProgress.positionSeconds,
                video.durationSeconds))
        .from(watchProgress)
        .join(video)
        .on(video.id.eq(watchProgress.id.videoId))
        .join(work)
        .on(work.id.eq(video.workId))
        .leftJoin(season)
        .on(season.id.eq(video.seasonId))
        .where(
            watchProgress.id.userId.eq(userId),
            video.status.eq(PublicationStatus.PUBLISHED),
            work.status.eq(PublicationStatus.PUBLISHED))
        .orderBy(watchProgress.lastWatchedAt.desc(), watchProgress.id.videoId.desc())
        .limit(limit)
        .fetch();
  }
}
