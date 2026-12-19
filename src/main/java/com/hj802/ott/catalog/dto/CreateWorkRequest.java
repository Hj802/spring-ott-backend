package com.hj802.ott.catalog.dto;

import com.hj802.ott.catalog.entity.WorkKind;
import com.hj802.ott.global.web.JsonFields;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import tools.jackson.databind.JsonNode;

/**
 * CreateWork (api.md section 6). posterKey defaults to null and genreIds to an empty list; status
 * and other internal fields are not accepted.
 */
public record CreateWorkRequest(
    String title,
    WorkKind kind,
    String synopsis,
    LocalDate releaseDate,
    String posterKey,
    List<Long> genreIds) {
  public static final int MAX_TITLE = 200;
  public static final int MAX_SYNOPSIS = 10_000;
  public static final int MAX_GENRES = 50;

  private static final Set<String> PROPERTIES =
      Set.of("title", "kind", "synopsis", "releaseDate", "posterKey", "genreIds");

  public static CreateWorkRequest from(JsonNode body) {
    JsonFields fields =
        JsonFields.object(body, PROPERTIES)
            .require("title")
            .require("kind")
            .require("synopsis")
            .require("releaseDate");
    if (fields.has("genreIds")) {
      fields.rejectNull("genreIds");
    }
    CreateWorkRequest request =
        new CreateWorkRequest(
            fields.trimmedText("title", MAX_TITLE),
            fields.enumValue("kind", WorkKind.class),
            fields.content("synopsis", MAX_SYNOPSIS),
            fields.date("releaseDate"),
            fields.storageKey("posterKey"),
            fields.has("genreIds") ? fields.distinctIds("genreIds", MAX_GENRES) : List.of());
    fields.validate();
    return request;
  }
}
