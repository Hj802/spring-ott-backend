package com.hj802.ott.playback.service;

import com.hj802.ott.catalog.dto.PlayableVideo;
import com.hj802.ott.catalog.service.VideoService;
import com.hj802.ott.global.exception.ApiException;
import com.hj802.ott.global.exception.ErrorCode;
import com.hj802.ott.playback.dto.PlaybackResponse;
import com.hj802.ott.progress.service.WatchProgressService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Playback information: the media address plus the caller's latest resume position and version. The
 * address alone grants nothing; the media endpoint re-checks login and publication per request
 * (Nginx auth handoff, a later task). Spring never sends video bytes.
 */
@Service
public class PlaybackService {
  static final String MEDIA_PATH = "/media/videos/";

  private final VideoService videoService;
  private final WatchProgressService watchProgressService;

  public PlaybackService(VideoService videoService, WatchProgressService watchProgressService) {
    this.videoService = videoService;
    this.watchProgressService = watchProgressService;
  }

  @Transactional(readOnly = true)
  public PlaybackResponse playback(long userId, long videoId) {
    PlayableVideo video =
        videoService.findPlayable(videoId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
    return new PlaybackResponse(
        video.id(),
        video.durationSeconds(),
        MEDIA_PATH + video.id(),
        watchProgressService.findResume(userId, videoId));
  }
}
