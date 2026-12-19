package com.hj802.ott.progress.controller;

import com.hj802.ott.global.web.PathIds;
import com.hj802.ott.global.web.QueryParameters;
import com.hj802.ott.progress.dto.ProgressResponse;
import com.hj802.ott.progress.dto.RecentListResponse;
import com.hj802.ott.progress.dto.SaveProgressRequest;
import com.hj802.ott.progress.service.WatchProgressService;
import com.hj802.ott.user.service.LoginUser;
import java.util.Set;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/** The owner is always the logged-in user; no user ID is accepted from the request. */
@RestController
public class WatchProgressController {
  private final WatchProgressService watchProgressService;

  public WatchProgressController(WatchProgressService watchProgressService) {
    this.watchProgressService = watchProgressService;
  }

  @PutMapping("/api/me/watch-progress/{videoId}")
  public ProgressResponse save(
      @PathVariable String videoId,
      @RequestBody JsonNode body,
      @RequestParam MultiValueMap<String, String> query,
      @AuthenticationPrincipal LoginUser user) {
    long id = PathIds.parse("videoId", videoId);
    QueryParameters.of(query, Set.of()).validate();
    return watchProgressService.save(user.id(), id, SaveProgressRequest.from(body));
  }

  @GetMapping("/api/me/watch-progress")
  public RecentListResponse recent(
      @RequestParam MultiValueMap<String, String> query, @AuthenticationPrincipal LoginUser user) {
    QueryParameters.of(query, Set.of()).validate();
    return watchProgressService.findRecent(user.id());
  }
}
