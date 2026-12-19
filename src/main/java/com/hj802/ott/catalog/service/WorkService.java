package com.hj802.ott.catalog.service;

import com.hj802.ott.catalog.dto.GenreResponse;
import com.hj802.ott.catalog.dto.WorkCardResponse;
import com.hj802.ott.catalog.dto.WorkDetailResponse;
import com.hj802.ott.catalog.dto.WorkSearchCondition;
import com.hj802.ott.catalog.entity.WorkKind;
import com.hj802.ott.catalog.repository.WorkQueryRepository;
import com.hj802.ott.global.exception.ApiException;
import com.hj802.ott.global.exception.ErrorCode;
import com.hj802.ott.global.web.PageQuery;
import com.hj802.ott.global.web.PageResponse;
import java.util.List;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WorkService {
  public static final String WORK_LIST_CACHE = "workList";

  private final WorkQueryRepository workQueryRepository;

  public WorkService(WorkQueryRepository workQueryRepository) {
    this.workQueryRepository = workQueryRepository;
  }

  /**
   * Cached when there is no title search and the page is one of the first five. Those keys are few
   * (genre x year x kind x page x size) and shared by every user; free-text searches would create
   * keys that are rarely reused. The cached page holds only public card data, no user data. Entries
   * expire by TTL. Admin changes to listed works clear the cache after commit (WorkListCache).
   */
  @Cacheable(
      cacheNames = WORK_LIST_CACHE,
      key =
          "'g' + #condition.genreId() + ':y' + #condition.year() + ':k' + #condition.kind()"
              + " + ':p' + #page.page() + ':s' + #page.size()",
      condition = "#condition.q() == null and #page.page() < 5")
  @Transactional(readOnly = true)
  public PageResponse<WorkCardResponse> findPublishedWorks(
      WorkSearchCondition condition, PageQuery page) {
    return PageResponse.fromLookahead(
        workQueryRepository.findPublishedCards(condition, page),
        page,
        row ->
            new WorkCardResponse(
                row.id(), row.title(), PosterUrls.of(row.posterKey()), row.kind()));
  }

  /**
   * Published work detail in three queries: the work, its genres, and either the published movie
   * video or the seasons that have a published episode. Episodes are listed per season separately.
   */
  @Transactional(readOnly = true)
  public WorkDetailResponse findPublishedWork(long workId) {
    WorkQueryRepository.WorkDetailRow row =
        workQueryRepository
            .findPublishedDetail(workId)
            .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
    List<GenreResponse> genres = workQueryRepository.findGenres(workId);
    boolean movie = row.kind() == WorkKind.MOVIE;
    return new WorkDetailResponse(
        row.id(),
        row.title(),
        row.kind(),
        row.synopsis(),
        PosterUrls.of(row.posterKey()),
        row.releaseDate(),
        genres,
        movie ? List.of() : workQueryRepository.findSeasonsWithPublishedEpisodes(workId),
        movie ? workQueryRepository.findPublishedMovieVideo(workId).orElse(null) : null);
  }
}
