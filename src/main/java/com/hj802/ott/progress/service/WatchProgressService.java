package com.hj802.ott.progress.service;

import com.hj802.ott.catalog.dto.PlayableVideo;
import com.hj802.ott.catalog.service.PosterUrls;
import com.hj802.ott.catalog.service.VideoService;
import com.hj802.ott.global.exception.ApiError;
import com.hj802.ott.global.exception.ApiException;
import com.hj802.ott.global.exception.ErrorCode;
import com.hj802.ott.progress.dto.ProgressResponse;
import com.hj802.ott.progress.dto.RecentItemResponse;
import com.hj802.ott.progress.dto.RecentListResponse;
import com.hj802.ott.progress.dto.ResumeResponse;
import com.hj802.ott.progress.dto.SaveProgressRequest;
import com.hj802.ott.progress.repository.WatchProgressQueryRepository;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Watch progress with the expectedVersion contract (api.md section 5): a first save INSERTs version
 * 0, later saves are one conditional UPDATE, and a lost race returns 409 with the latest record.
 * Every success is committed to MySQL before the response (no write-back yet).
 */
@Service
public class WatchProgressService {
  static final int RECENT_LIMIT = 20;
  private static final int MYSQL_DUPLICATE_KEY = 1062;

  private final WatchProgressQueryRepository repository;
  private final VideoService videoService;
  private final TransactionTemplate writeTransaction;
  private final TransactionTemplate readTransaction;
  private final Clock clock = Clock.systemUTC();

  public WatchProgressService(
      WatchProgressQueryRepository repository,
      VideoService videoService,
      PlatformTransactionManager transactionManager) {
    this.repository = repository;
    this.videoService = videoService;
    // READ COMMITTED: after a conditional UPDATE matches no row, the follow-up SELECT must see the
    // version the winning request committed. Under MySQL's default REPEATABLE READ it would read
    // the snapshot taken at the transaction's first read and could report a stale version.
    this.writeTransaction = new TransactionTemplate(transactionManager);
    this.writeTransaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    this.readTransaction = new TransactionTemplate(transactionManager);
    this.readTransaction.setReadOnly(true);
  }

  /** Reading never creates or updates a record (api.md: GET does not change progress). */
  @Transactional(readOnly = true)
  public ResumeResponse findResume(long userId, long videoId) {
    return repository.findResume(userId, videoId).orElse(ResumeResponse.START);
  }

  public ProgressResponse save(long userId, long videoId, SaveProgressRequest request) {
    Instant acceptedAt = clock.instant().truncatedTo(ChronoUnit.MICROS);
    return request.expectedVersion() == null
        ? create(userId, videoId, request.positionSeconds(), acceptedAt)
        : update(userId, videoId, request, acceptedAt);
  }

  private ProgressResponse create(long userId, long videoId, int position, Instant acceptedAt) {
    try {
      return writeTransaction.execute(
          status -> {
            checkPlayablePosition(videoId, position);
            repository.insertFirst(userId, videoId, position, acceptedAt);
            return new ProgressResponse(videoId, position, 0L);
          });
    } catch (DataIntegrityViolationException exception) {
      if (!isDuplicateKey(exception)) {
        throw exception;
      }
      // The failed INSERT rolled its transaction back, so the latest row is read in a new one.
      ProgressResponse current =
          readTransaction.execute(status -> repository.findProgress(userId, videoId).orElse(null));
      throw ApiException.conflict(ErrorCode.PROGRESS_CONFLICT, current);
    }
  }

  private ProgressResponse update(
      long userId, long videoId, SaveProgressRequest request, Instant acceptedAt) {
    long expected = request.expectedVersion();
    return writeTransaction.execute(
        status -> {
          checkPlayablePosition(videoId, request.positionSeconds());
          long updated =
              repository.updateIfVersion(
                  userId, videoId, request.positionSeconds(), acceptedAt, expected);
          if (updated == 0) {
            // Another save won, or there is no record yet (current = null).
            throw ApiException.conflict(
                ErrorCode.PROGRESS_CONFLICT, repository.findProgress(userId, videoId).orElse(null));
          }
          return new ProgressResponse(videoId, request.positionSeconds(), expected + 1);
        });
  }

  /** Missing or hidden video is 404; a position past the end of the video is 400. */
  private void checkPlayablePosition(long videoId, int position) {
    PlayableVideo video =
        videoService.findPlayable(videoId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
    if (position > video.durationSeconds()) {
      throw ApiException.invalid(
          List.of(
              new ApiError.FieldError(
                  "positionSeconds", "0~" + video.durationSeconds() + "초여야 합니다.")));
    }
  }

  @Transactional(readOnly = true)
  public RecentListResponse findRecent(long userId) {
    return new RecentListResponse(
        repository.findRecent(userId, RECENT_LIMIT).stream()
            .map(
                row ->
                    new RecentItemResponse(
                        row.videoId(),
                        row.workId(),
                        row.workTitle(),
                        PosterUrls.of(row.posterKey()),
                        row.videoTitle(),
                        row.seasonNumber(),
                        row.episodeNumber(),
                        row.positionSeconds(),
                        row.durationSeconds()))
            .toList());
  }

  private static boolean isDuplicateKey(DataIntegrityViolationException exception) {
    for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
      if (cause instanceof SQLException sql && sql.getErrorCode() == MYSQL_DUPLICATE_KEY) {
        return true;
      }
    }
    return false;
  }
}
