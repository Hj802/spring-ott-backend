package com.hj802.ott.catalog.service;

import com.hj802.ott.catalog.dto.PlayableVideo;
import com.hj802.ott.catalog.dto.VideoItemResponse;
import com.hj802.ott.catalog.repository.VideoQueryRepository;
import com.hj802.ott.global.exception.ApiException;
import com.hj802.ott.global.exception.ErrorCode;
import com.hj802.ott.global.web.PageQuery;
import com.hj802.ott.global.web.PageResponse;
import java.util.Optional;
import java.util.function.Function;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class VideoService {
  private final VideoQueryRepository videoQueryRepository;

  public VideoService(VideoQueryRepository videoQueryRepository) {
    this.videoQueryRepository = videoQueryRepository;
  }

  /**
   * Episodes of a season. A missing season or a season of a non-public work is 404; a season of a
   * public work without published episodes is 200 with an empty page, revealing no drafts.
   */
  @Transactional(readOnly = true)
  public PageResponse<VideoItemResponse> findPublishedEpisodes(long seasonId, PageQuery page) {
    if (!videoQueryRepository.isSeasonOfPublishedWork(seasonId)) {
      throw new ApiException(ErrorCode.NOT_FOUND);
    }
    return PageResponse.fromLookahead(
        videoQueryRepository.findPublishedEpisodes(seasonId, page), page, Function.identity());
  }

  @Transactional(readOnly = true)
  public Optional<PlayableVideo> findPlayable(long videoId) {
    return videoQueryRepository.findPlayable(videoId);
  }
}
