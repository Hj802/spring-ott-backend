package com.hj802.ott.catalog.repository;

import static com.hj802.ott.catalog.entity.QGenre.genre;
import static com.hj802.ott.catalog.entity.QSeason.season;
import static com.hj802.ott.catalog.entity.QVideo.video;
import static com.hj802.ott.catalog.entity.QWork.work;
import static com.hj802.ott.catalog.entity.QWorkGenre.workGenre;

import com.hj802.ott.catalog.dto.AdminSeasonResponse;
import com.hj802.ott.catalog.dto.AdminVideoResponse;
import com.hj802.ott.catalog.dto.AdminWorkSearchCondition;
import com.hj802.ott.catalog.entity.PublicationStatus;
import com.hj802.ott.catalog.entity.Work;
import com.hj802.ott.catalog.entity.WorkGenre;
import com.hj802.ott.catalog.entity.WorkKind;
import com.hj802.ott.global.web.PageQuery;
import com.querydsl.core.BooleanBuilder;
import com.querydsl.core.types.Projections;
import com.querydsl.jpa.impl.JPAQueryFactory;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * Admin access to works. Writes flush at once so constraint failures surface here, translated to
 * Spring {@code DataAccessException}s, instead of at commit.
 */
@Repository
public class AdminWorkRepository {
  private final EntityManager entityManager;
  private final JPAQueryFactory queryFactory;

  public AdminWorkRepository(EntityManager entityManager, JPAQueryFactory queryFactory) {
    this.entityManager = entityManager;
    this.queryFactory = queryFactory;
  }

  public Work insert(Work newWork) {
    entityManager.persist(newWork);
    entityManager.flush();
    return newWork;
  }

  /**
   * {@code SELECT ... FOR UPDATE} on the works row. Every admin change of a work and its children
   * takes this lock first, so they run one at a time per work, also across servers.
   */
  public Optional<Work> lock(long workId) {
    return Optional.ofNullable(
        entityManager.find(Work.class, workId, LockModeType.PESSIMISTIC_WRITE));
  }

  /**
   * Locks the existing genre rows in ID order ({@code FOR SHARE}) and returns their IDs. A genre
   * delete needs an exclusive lock on its row, so it cannot remove a genre between this check and
   * the link INSERT.
   */
  public List<Long> lockGenresForLink(List<Long> genreIds) {
    if (genreIds.isEmpty()) {
      return List.of();
    }
    return queryFactory
        .select(genre.id)
        .from(genre)
        .where(genre.id.in(genreIds))
        .orderBy(genre.id.asc())
        .setLockMode(LockModeType.PESSIMISTIC_READ)
        .fetch();
  }

  /** Replaces every link of the work: one DELETE, then one INSERT per genre. */
  public void replaceLinks(long workId, List<Long> genreIds) {
    queryFactory.delete(workGenre).where(workGenre.id.workId.eq(workId)).execute();
    for (Long genreId : genreIds) {
      entityManager.persist(new WorkGenre(workId, genreId));
    }
    entityManager.flush();
  }

  public boolean hasSeasonsOrVideos(long workId) {
    return queryFactory.selectOne().from(season).where(season.workId.eq(workId)).fetchFirst()
            != null
        || queryFactory.selectOne().from(video).where(video.workId.eq(workId)).fetchFirst() != null;
  }

  public void delete(Work lockedWork) {
    queryFactory.delete(workGenre).where(workGenre.id.workId.eq(lockedWork.getId())).execute();
    entityManager.remove(lockedWork);
    entityManager.flush();
  }

  /** Flushes pending entity changes so the following read and the constraints see them. */
  public void flush() {
    entityManager.flush();
  }

  public record AdminWorkCardRow(
      Long id,
      String title,
      String posterKey,
      WorkKind kind,
      PublicationStatus status,
      LocalDate releaseDate) {}

  /**
   * Works of every status (or one status) in the public list order, fetching {@code size + 1} rows.
   * Without a status filter there is no index prefix for the sort; admin traffic is small.
   */
  public List<AdminWorkCardRow> findCards(AdminWorkSearchCondition condition, PageQuery page) {
    BooleanBuilder where = WorkQueryRepository.searchFilters(condition.filters());
    if (condition.status() != null) {
      where.and(work.status.eq(condition.status()));
    }
    return queryFactory
        .select(
            Projections.constructor(
                AdminWorkCardRow.class,
                work.id,
                work.title,
                work.posterKey,
                work.kind,
                work.status,
                work.releaseDate))
        .from(work)
        .where(where)
        .orderBy(work.releaseDate.desc(), work.id.desc())
        .offset(page.offset())
        .limit(page.size() + 1L)
        .fetch();
  }

  public record AdminWorkRow(
      Long id,
      WorkKind kind,
      String title,
      String synopsis,
      String posterKey,
      LocalDate releaseDate,
      PublicationStatus status,
      Instant createdAt,
      Instant updatedAt) {}

  public Optional<AdminWorkRow> findDetail(long workId) {
    return Optional.ofNullable(
        queryFactory
            .select(
                Projections.constructor(
                    AdminWorkRow.class,
                    work.id,
                    work.kind,
                    work.title,
                    work.synopsis,
                    work.posterKey,
                    work.releaseDate,
                    work.status,
                    work.createdAt,
                    work.updatedAt))
            .from(work)
            .where(work.id.eq(workId))
            .fetchOne());
  }

  /** Every season of the work in number order, whatever the state of its episodes. */
  public List<AdminSeasonResponse> findSeasons(long workId) {
    return queryFactory
        .select(
            Projections.constructor(
                AdminSeasonResponse.class,
                season.id,
                season.workId,
                season.seasonNumber,
                season.title,
                season.synopsis,
                season.releaseDate))
        .from(season)
        .where(season.workId.eq(workId))
        .orderBy(season.seasonNumber.asc())
        .fetch();
  }

  /** The movie video in any status (at most one per movie). */
  public Optional<AdminVideoResponse> findMovieVideo(long workId) {
    return Optional.ofNullable(
        queryFactory
            .select(
                Projections.constructor(
                    AdminVideoResponse.class,
                    video.id,
                    video.workId,
                    video.seasonId,
                    video.episodeNumber,
                    video.title,
                    video.durationSeconds,
                    video.storageKey,
                    video.status,
                    video.createdAt,
                    video.updatedAt))
            .from(video)
            .where(video.workId.eq(workId), video.seasonId.isNull())
            .fetchFirst());
  }
}
