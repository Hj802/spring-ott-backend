package com.hj802.ott.catalog.repository;

import static com.hj802.ott.catalog.entity.QGenre.genre;
import static com.hj802.ott.catalog.entity.QSeason.season;
import static com.hj802.ott.catalog.entity.QVideo.video;
import static com.hj802.ott.catalog.entity.QWork.work;
import static com.hj802.ott.catalog.entity.QWorkGenre.workGenre;

import com.hj802.ott.catalog.dto.GenreResponse;
import com.hj802.ott.catalog.dto.MovieVideoResponse;
import com.hj802.ott.catalog.dto.SeasonSummaryResponse;
import com.hj802.ott.catalog.dto.WorkSearchCondition;
import com.hj802.ott.catalog.entity.PublicationStatus;
import com.hj802.ott.catalog.entity.WorkKind;
import com.hj802.ott.global.web.PageQuery;
import com.querydsl.core.BooleanBuilder;
import com.querydsl.core.types.Projections;
import com.querydsl.jpa.JPAExpressions;
import com.querydsl.jpa.impl.JPAQueryFactory;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class WorkQueryRepository {
  private final JPAQueryFactory queryFactory;

  public WorkQueryRepository(JPAQueryFactory queryFactory) {
    this.queryFactory = queryFactory;
  }

  public record WorkCardRow(Long id, String title, String posterKey, WorkKind kind) {}

  /**
   * Published works in release_date DESC, id DESC order as one SELECT of the card columns. Fetches
   * {@code size + 1} rows so the caller can tell whether another page exists without COUNT.
   */
  public List<WorkCardRow> findPublishedCards(WorkSearchCondition condition, PageQuery page) {
    BooleanBuilder where = new BooleanBuilder(work.status.eq(PublicationStatus.PUBLISHED));
    where.and(searchFilters(condition));
    return queryFactory
        .select(
            Projections.constructor(
                WorkCardRow.class, work.id, work.title, work.posterKey, work.kind))
        .from(work)
        .where(where)
        .orderBy(work.releaseDate.desc(), work.id.desc())
        .offset(page.offset())
        .limit(page.size() + 1L)
        .fetch();
  }

  /** Title/genre/year/kind filters shared by the public and admin lists, joined with AND. */
  static BooleanBuilder searchFilters(WorkSearchCondition condition) {
    BooleanBuilder where = new BooleanBuilder();
    if (condition.q() != null) {
      // contains() escapes % and _ so the text matches literally.
      where.and(work.title.contains(condition.q()));
    }
    if (condition.genreId() != null) {
      where.and(
          JPAExpressions.selectOne()
              .from(workGenre)
              .where(workGenre.id.workId.eq(work.id), workGenre.id.genreId.eq(condition.genreId()))
              .exists());
    }
    if (condition.year() != null) {
      // A date range instead of YEAR(release_date) keeps the column comparable to an index.
      where.and(
          work.releaseDate.between(
              LocalDate.of(condition.year(), 1, 1), LocalDate.of(condition.year(), 12, 31)));
    }
    if (condition.kind() != null) {
      where.and(work.kind.eq(condition.kind()));
    }
    return where;
  }

  public record WorkDetailRow(
      Long id,
      String title,
      WorkKind kind,
      String synopsis,
      String posterKey,
      LocalDate releaseDate) {}

  /** Empty for a missing work and for DRAFT/ARCHIVED works alike, so both become 404. */
  public Optional<WorkDetailRow> findPublishedDetail(long workId) {
    return Optional.ofNullable(
        queryFactory
            .select(
                Projections.constructor(
                    WorkDetailRow.class,
                    work.id,
                    work.title,
                    work.kind,
                    work.synopsis,
                    work.posterKey,
                    work.releaseDate))
            .from(work)
            .where(work.id.eq(workId), work.status.eq(PublicationStatus.PUBLISHED))
            .fetchOne());
  }

  /** Genres of one work in name order, ID as the tie breaker, as one join query. */
  public List<GenreResponse> findGenres(long workId) {
    return queryFactory
        .select(Projections.constructor(GenreResponse.class, genre.id, genre.name))
        .from(workGenre)
        .join(genre)
        .on(genre.id.eq(workGenre.id.genreId))
        .where(workGenre.id.workId.eq(workId))
        .orderBy(genre.name.asc(), genre.id.asc())
        .fetch();
  }

  /** Seasons that currently have at least one PUBLISHED episode, in season number order. */
  public List<SeasonSummaryResponse> findSeasonsWithPublishedEpisodes(long workId) {
    return queryFactory
        .select(
            Projections.constructor(
                SeasonSummaryResponse.class, season.id, season.seasonNumber, season.title))
        .from(season)
        .where(
            season.workId.eq(workId),
            JPAExpressions.selectOne()
                .from(video)
                .where(video.seasonId.eq(season.id), video.status.eq(PublicationStatus.PUBLISHED))
                .exists())
        .orderBy(season.seasonNumber.asc())
        .fetch();
  }

  /** The published main video of a movie (a movie has at most one video, enforced on create). */
  public Optional<MovieVideoResponse> findPublishedMovieVideo(long workId) {
    return Optional.ofNullable(
        queryFactory
            .select(
                Projections.constructor(MovieVideoResponse.class, video.id, video.durationSeconds))
            .from(video)
            .where(
                video.workId.eq(workId),
                video.seasonId.isNull(),
                video.status.eq(PublicationStatus.PUBLISHED))
            .fetchFirst());
  }
}
