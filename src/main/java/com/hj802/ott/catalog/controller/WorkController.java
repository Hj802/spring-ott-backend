package com.hj802.ott.catalog.controller;

import com.hj802.ott.catalog.dto.WorkCardResponse;
import com.hj802.ott.catalog.dto.WorkDetailResponse;
import com.hj802.ott.catalog.dto.WorkSearchCondition;
import com.hj802.ott.catalog.entity.WorkKind;
import com.hj802.ott.catalog.service.WorkService;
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
public class WorkController {
  private static final Set<String> LIST_PARAMETERS =
      Set.of("page", "size", "q", "genreId", "year", "kind");

  private final WorkService workService;

  public WorkController(WorkService workService) {
    this.workService = workService;
  }

  @GetMapping("/api/works")
  public PageResponse<WorkCardResponse> list(@RequestParam MultiValueMap<String, String> query) {
    QueryParameters parameters = QueryParameters.of(query, LIST_PARAMETERS);
    PageQuery page = parameters.page();
    WorkSearchCondition condition =
        new WorkSearchCondition(
            parameters.optionalText("q", 200),
            parameters.optionalId("genreId"),
            parameters.optionalInteger("year", 1000, 9999),
            parameters.optionalEnum("kind", WorkKind.class));
    parameters.validate();
    return workService.findPublishedWorks(condition, page);
  }

  @GetMapping("/api/works/{workId}")
  public WorkDetailResponse detail(
      @PathVariable String workId, @RequestParam MultiValueMap<String, String> query) {
    long id = PathIds.parse("workId", workId);
    QueryParameters.of(query, Set.of()).validate();
    return workService.findPublishedWork(id);
  }
}
