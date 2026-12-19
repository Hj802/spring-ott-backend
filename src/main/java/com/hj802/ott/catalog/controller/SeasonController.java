package com.hj802.ott.catalog.controller;

import com.hj802.ott.catalog.dto.VideoItemResponse;
import com.hj802.ott.catalog.service.VideoService;
import com.hj802.ott.global.web.PageQuery;
import com.hj802.ott.global.web.PageResponse;
import com.hj802.ott.global.web.PathIds;
import com.hj802.ott.global.web.QueryParameters;
import java.util.Set;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SeasonController {
  private static final Set<String> LIST_PARAMETERS = Set.of("page", "size");

  private final VideoService videoService;

  public SeasonController(VideoService videoService) {
    this.videoService = videoService;
  }

  @GetMapping("/api/seasons/{seasonId}/videos")
  public PageResponse<VideoItemResponse> episodes(
      @PathVariable String seasonId, @RequestParam MultiValueMap<String, String> query) {
    long id = PathIds.parse("seasonId", seasonId);
    QueryParameters parameters = QueryParameters.of(query, LIST_PARAMETERS);
    PageQuery page = parameters.page();
    parameters.validate();
    return videoService.findPublishedEpisodes(id, page);
  }
}
