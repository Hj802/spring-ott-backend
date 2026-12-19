package com.hj802.ott.catalog.repository;

import static com.hj802.ott.catalog.entity.QSeason.season;
import static com.hj802.ott.catalog.entity.QVideo.video;
import static com.hj802.ott.catalog.entity.QWork.work;

import com.hj802.ott.catalog.dto.PlayableVideo;
import com.hj802.ott.catalog.dto.VideoItemResponse;
import com.hj802.ott.catalog.entity.PublicationStatus;
import com.hj802.ott.global.web.PageQuery;
import com.querydsl.core.types.Projections;
import com.querydsl.jpa.impl.JPAQueryFactory;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class VideoQueryRepository {
  private final JPAQueryFactory queryFactory;

  public VideoQueryRepository(JPAQueryFactory queryFactory) {
    this.queryFactory = queryFactory;
  }

  /** True when the season exists and its work is PUBLISHED; season status itself is not stored. */
  public boolean isSeasonOfPublishedWork(long seasonId) {
    return queryFactory
            .selectOne()
            .from(season)
            .join(work)
            .on(work.id.eq(season.workId))
            .where(season.id.eq(seasonId), work.status.eq(PublicationStatus.PUBLISHED))
            .fetchFirst()
        != null;
  }

  /** PUBLISHED episodes in episode number order; fetches size + 1 rows for hasNext. */
  public List<VideoItemResponse> findPublishedEpisodes(long seasonId, PageQuery page) {
    return queryFactory
        .select(
            Projections.constructor(
                VideoItemResponse.class,
                video.id,
                video.episodeNumber,
                video.title,
                video.durationSeconds))
        .from(video)
        .where(video.seasonId.eq(seasonId), video.status.eq(PublicationStatus.PUBLISHED))
        .orderBy(video.episodeNumber.asc())
        .offset(page.offset())
        .limit(page.size() + 1L)
        .fetch();
  }

  /** A video that may be played: the video and its work are both PUBLISHED. */
  public Optional<PlayableVideo> findPlayable(long videoId) {
    return Optional.ofNullable(
        queryFactory
            .select(Projections.constructor(PlayableVideo.class, video.id, video.durationSeconds))
            .from(video)
            .join(work)
            .on(work.id.eq(video.workId))
            .where(
                video.id.eq(videoId),
                video.status.eq(PublicationStatus.PUBLISHED),
                work.status.eq(PublicationStatus.PUBLISHED))
            .fetchOne());
  }
}
