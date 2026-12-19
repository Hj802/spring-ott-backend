package com.hj802.ott.catalog.controller;

import com.hj802.ott.catalog.dto.AdminCreatedResponse;
import com.hj802.ott.catalog.dto.AdminWorkCardResponse;
import com.hj802.ott.catalog.dto.AdminWorkDetailResponse;
import com.hj802.ott.catalog.dto.AdminWorkSearchCondition;
import com.hj802.ott.catalog.dto.CreateWorkRequest;
import com.hj802.ott.catalog.dto.UpdateWorkRequest;
import com.hj802.ott.catalog.dto.WorkGenresRequest;
import com.hj802.ott.catalog.dto.WorkSearchCondition;
import com.hj802.ott.catalog.entity.PublicationStatus;
import com.hj802.ott.catalog.entity.WorkKind;
import com.hj802.ott.catalog.service.AdminWorkService;
import com.hj802.ott.global.web.PageQuery;
import com.hj802.ott.global.web.PageResponse;
import com.hj802.ott.global.web.PathIds;
import com.hj802.ott.global.web.QueryParameters;
import java.net.URI;
import java.util.Set;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/** ADMIN only (SecurityConfiguration); every change also needs the CSRF header. */
@RestController
public class AdminWorkController {
  private static final Set<String> LIST_PARAMETERS =
      Set.of("page", "size", "q", "genreId", "year", "kind", "status");

  private final AdminWorkService adminWorkService;

  public AdminWorkController(AdminWorkService adminWorkService) {
    this.adminWorkService = adminWorkService;
  }

  @PostMapping("/api/admin/works")
  public ResponseEntity<AdminCreatedResponse> create(
      @RequestBody JsonNode body, @RequestParam MultiValueMap<String, String> query) {
    QueryParameters.of(query, Set.of()).validate();
    AdminCreatedResponse created = adminWorkService.create(CreateWorkRequest.from(body));
    return ResponseEntity.created(URI.create("/api/admin/works/" + created.id())).body(created);
  }

  @GetMapping("/api/admin/works")
  public PageResponse<AdminWorkCardResponse> list(
      @RequestParam MultiValueMap<String, String> query) {
    QueryParameters parameters = QueryParameters.of(query, LIST_PARAMETERS);
    PageQuery page = parameters.page();
    AdminWorkSearchCondition condition =
        new AdminWorkSearchCondition(
            new WorkSearchCondition(
                parameters.optionalText("q", 200),
                parameters.optionalId("genreId"),
                parameters.optionalInteger("year", 1000, 9999),
                parameters.optionalEnum("kind", WorkKind.class)),
            parameters.optionalEnum("status", PublicationStatus.class));
    parameters.validate();
    return adminWorkService.findWorks(condition, page);
  }

  @GetMapping("/api/admin/works/{workId}")
  public AdminWorkDetailResponse detail(
      @PathVariable String workId, @RequestParam MultiValueMap<String, String> query) {
    long id = PathIds.parse("workId", workId);
    QueryParameters.of(query, Set.of()).validate();
    return adminWorkService.findWork(id);
  }

  @PatchMapping("/api/admin/works/{workId}")
  public AdminWorkDetailResponse update(
      @PathVariable String workId,
      @RequestBody JsonNode body,
      @RequestParam MultiValueMap<String, String> query) {
    long id = PathIds.parse("workId", workId);
    QueryParameters.of(query, Set.of()).validate();
    return adminWorkService.update(id, UpdateWorkRequest.from(body));
  }

  @DeleteMapping("/api/admin/works/{workId}")
  public ResponseEntity<Void> delete(
      @PathVariable String workId, @RequestParam MultiValueMap<String, String> query) {
    long id = PathIds.parse("workId", workId);
    QueryParameters.of(query, Set.of()).validate();
    adminWorkService.delete(id);
    return ResponseEntity.noContent().build();
  }

  @PutMapping("/api/admin/works/{workId}/genres")
  public ResponseEntity<Void> replaceGenres(
      @PathVariable String workId,
      @RequestBody JsonNode body,
      @RequestParam MultiValueMap<String, String> query) {
    long id = PathIds.parse("workId", workId);
    QueryParameters.of(query, Set.of()).validate();
    adminWorkService.replaceGenres(id, WorkGenresRequest.from(body).genreIds());
    return ResponseEntity.noContent().build();
  }
}
