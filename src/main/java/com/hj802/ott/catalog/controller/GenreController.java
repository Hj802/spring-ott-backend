package com.hj802.ott.catalog.controller;

import com.hj802.ott.catalog.dto.GenreResponse;
import com.hj802.ott.catalog.service.GenreService;
import com.hj802.ott.global.web.PageQuery;
import com.hj802.ott.global.web.PageResponse;
import com.hj802.ott.global.web.QueryParameters;
import java.util.Set;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class GenreController {
  private static final Set<String> LIST_PARAMETERS = Set.of("page", "size");

  private final GenreService genreService;

  public GenreController(GenreService genreService) {
    this.genreService = genreService;
  }

  @GetMapping("/api/genres")
  public PageResponse<GenreResponse> list(@RequestParam MultiValueMap<String, String> query) {
    QueryParameters parameters = QueryParameters.of(query, LIST_PARAMETERS);
    PageQuery page = parameters.page();
    parameters.validate();
    return genreService.findGenres(page);
  }
}
