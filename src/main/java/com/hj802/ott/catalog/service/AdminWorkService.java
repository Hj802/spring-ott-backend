package com.hj802.ott.catalog.service;

import com.hj802.ott.catalog.dto.AdminCreatedResponse;
import com.hj802.ott.catalog.dto.AdminWorkCardResponse;
import com.hj802.ott.catalog.dto.AdminWorkDetailResponse;
import com.hj802.ott.catalog.dto.AdminWorkSearchCondition;
import com.hj802.ott.catalog.dto.CreateWorkRequest;
import com.hj802.ott.catalog.dto.UpdateWorkRequest;
import com.hj802.ott.catalog.entity.PublicationStatus;
import com.hj802.ott.catalog.entity.Work;
import com.hj802.ott.catalog.entity.WorkKind;
import com.hj802.ott.catalog.repository.AdminWorkRepository;
import com.hj802.ott.catalog.repository.WorkQueryRepository;
import com.hj802.ott.global.exception.ApiError;
import com.hj802.ott.global.exception.ApiException;
import com.hj802.ott.global.exception.ErrorCode;
import com.hj802.ott.global.exception.MySqlErrors;
import com.hj802.ott.global.web.PageQuery;
import com.hj802.ott.global.web.PageResponse;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Admin work management (api.md section 6). Every change locks the works row first and checks the
 * current state after the lock. Publish/archive and seasons/videos are added in a later change.
 */
@Service
public class AdminWorkService {
  private final AdminWorkRepository repository;
  private final WorkQueryRepository workQueryRepository;
  private final AdminTransactions transactions;
  private final WorkListCache workListCache;

  public AdminWorkService(
      AdminWorkRepository repository,
      WorkQueryRepository workQueryRepository,
      AdminTransactions transactions,
      WorkListCache workListCache) {
    this.repository = repository;
    this.workQueryRepository = workQueryRepository;
    this.transactions = transactions;
    this.workListCache = workListCache;
  }

  /** The work and its genre links in one transaction. A new DRAFT is not in the public list. */
  public AdminCreatedResponse create(CreateWorkRequest request) {
    return transactions.execute(
        () -> {
          Work work =
              repository.insert(
                  Work.draft(
                      request.kind(),
                      request.title(),
                      request.synopsis(),
                      request.posterKey(),
                      request.releaseDate()));
          linkGenres(work.getId(), request.genreIds());
          return new AdminCreatedResponse(work.getId(), work.getStatus());
        });
  }

  @Transactional(readOnly = true)
  public PageResponse<AdminWorkCardResponse> findWorks(
      AdminWorkSearchCondition condition, PageQuery page) {
    return PageResponse.fromLookahead(
        repository.findCards(condition, page),
        page,
        row ->
            new AdminWorkCardResponse(
                row.id(),
                row.title(),
                PosterUrls.of(row.posterKey()),
                row.kind(),
                row.status(),
                row.releaseDate()));
  }

  @Transactional(readOnly = true)
  public AdminWorkDetailResponse findWork(long workId) {
    return detail(workId);
  }

  /**
   * Changes the given fields under the row lock and returns the stored detail. When the work is
   * PUBLISHED the public list cache is cleared after the commit.
   */
  public AdminWorkDetailResponse update(long workId, UpdateWorkRequest request) {
    Result<AdminWorkDetailResponse> result =
        transactions.execute(
            () -> {
              Work work = lockOrNotFound(workId);
              if (request.title() != null) {
                work.changeTitle(request.title());
              }
              if (request.synopsis() != null) {
                work.changeSynopsis(request.synopsis());
              }
              if (request.releaseDate() != null) {
                work.changeReleaseDate(request.releaseDate());
              }
              if (request.posterKeyPresent()) {
                work.changePosterKey(request.posterKey());
              }
              repository.flush();
              return new Result<>(detail(workId), isListed(work));
            });
    evictIfListed(result.listed());
    return result.value();
  }

  /** Replaces all genre links. Unknown genre IDs are 400 and nothing changes. */
  public void replaceGenres(long workId, List<Long> genreIds) {
    boolean listed =
        transactions.execute(
            () -> {
              Work work = lockOrNotFound(workId);
              linkGenres(workId, genreIds);
              return isListed(work);
            });
    evictIfListed(listed);
  }

  /**
   * Only a DRAFT without seasons and videos is deleted, with its genre links. The FK RESTRICT
   * failure is also mapped, in case a child row was added outside the admin API.
   */
  public void delete(long workId) {
    try {
      transactions.run(
          () -> {
            Work work = lockOrNotFound(workId);
            if (work.getStatus() != PublicationStatus.DRAFT) {
              throw new ApiException(ErrorCode.INVALID_STATE);
            }
            if (repository.hasSeasonsOrVideos(workId)) {
              throw new ApiException(ErrorCode.RESOURCE_IN_USE);
            }
            repository.delete(work);
          });
    } catch (DataIntegrityViolationException exception) {
      if (MySqlErrors.is(exception, MySqlErrors.ROW_IS_REFERENCED)) {
        throw new ApiException(ErrorCode.RESOURCE_IN_USE);
      }
      throw exception;
    }
  }

  /** Locks the requested genres in ID order; any missing ID rejects the whole request. */
  private void linkGenres(long workId, List<Long> genreIds) {
    List<Long> found = repository.lockGenresForLink(genreIds);
    if (found.size() != genreIds.size()) {
      List<Long> missing = genreIds.stream().filter(id -> !found.contains(id)).toList();
      throw ApiException.invalid(
          List.of(new ApiError.FieldError("genreIds", "없는 장르 ID입니다: " + missing)));
    }
    repository.replaceLinks(workId, genreIds);
  }

  private Work lockOrNotFound(long workId) {
    return repository.lock(workId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
  }

  /** Three queries: the work, its genres, then the seasons of a series or the movie video. */
  private AdminWorkDetailResponse detail(long workId) {
    AdminWorkRepository.AdminWorkRow row =
        repository.findDetail(workId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
    boolean movie = row.kind() == WorkKind.MOVIE;
    return new AdminWorkDetailResponse(
        row.id(),
        row.kind(),
        row.title(),
        row.synopsis(),
        row.posterKey(),
        PosterUrls.of(row.posterKey()),
        row.releaseDate(),
        row.status(),
        workQueryRepository.findGenres(workId),
        movie ? List.of() : repository.findSeasons(workId),
        movie ? repository.findMovieVideo(workId).orElse(null) : null,
        row.createdAt(),
        row.updatedAt());
  }

  /** Only PUBLISHED works appear in the public list, so only their changes clear the cache. */
  private static boolean isListed(Work work) {
    return work.getStatus() == PublicationStatus.PUBLISHED;
  }

  private void evictIfListed(boolean listed) {
    if (listed) {
      workListCache.evictAll();
    }
  }

  private record Result<T>(T value, boolean listed) {}
}
