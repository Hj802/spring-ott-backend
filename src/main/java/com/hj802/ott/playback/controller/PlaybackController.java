package com.hj802.ott.playback.controller;

import com.hj802.ott.global.web.PathIds;
import com.hj802.ott.global.web.QueryParameters;
import com.hj802.ott.playback.dto.PlaybackResponse;
import com.hj802.ott.playback.service.PlaybackService;
import com.hj802.ott.user.service.LoginUser;
import java.util.Set;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PlaybackController {
  private final PlaybackService playbackService;

  public PlaybackController(PlaybackService playbackService) {
    this.playbackService = playbackService;
  }

  @GetMapping("/api/videos/{videoId}/playback")
  public PlaybackResponse playback(
      @PathVariable String videoId,
      @RequestParam MultiValueMap<String, String> query,
      @AuthenticationPrincipal LoginUser user) {
    long id = PathIds.parse("videoId", videoId);
    QueryParameters.of(query, Set.of()).validate();
    return playbackService.playback(user.id(), id);
  }
}
