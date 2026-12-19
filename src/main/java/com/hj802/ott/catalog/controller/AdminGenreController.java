package com.hj802.ott.catalog.controller;

import com.hj802.ott.catalog.dto.GenreNameRequest;
import com.hj802.ott.catalog.dto.GenreResponse;
import com.hj802.ott.catalog.service.AdminGenreService;
import com.hj802.ott.global.web.PathIds;
import com.hj802.ott.global.web.QueryParameters;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/** ADMIN only. Genres are listed through the shared GET /api/genres. */
@RestController
public class AdminGenreController {
  private final AdminGenreService adminGenreService;

  public AdminGenreController(AdminGenreService adminGenreService) {
    this.adminGenreService = adminGenreService;
  }

  @PostMapping("/api/admin/genres")
  public ResponseEntity<GenreResponse> create(
      @RequestBody JsonNode body, @RequestParam MultiValueMap<String, String> query) {
    QueryParameters.of(query, Set.of()).validate();
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(adminGenreService.create(GenreNameRequest.from(body).name()));
  }

  @PatchMapping("/api/admin/genres/{genreId}")
  public GenreResponse rename(
      @PathVariable String genreId,
      @RequestBody JsonNode body,
      @RequestParam MultiValueMap<String, String> query) {
    long id = PathIds.parse("genreId", genreId);
    QueryParameters.of(query, Set.of()).validate();
    return adminGenreService.rename(id, GenreNameRequest.from(body).name());
  }

  @DeleteMapping("/api/admin/genres/{genreId}")
  public ResponseEntity<Void> delete(
      @PathVariable String genreId, @RequestParam MultiValueMap<String, String> query) {
    long id = PathIds.parse("genreId", genreId);
    QueryParameters.of(query, Set.of()).validate();
    adminGenreService.delete(id);
    return ResponseEntity.noContent().build();
  }
}
