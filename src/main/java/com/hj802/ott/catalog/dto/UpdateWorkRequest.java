package com.hj802.ott.catalog.dto;

import com.hj802.ott.global.web.JsonFields;
import java.time.LocalDate;
import java.util.Set;
import tools.jackson.databind.JsonNode;

/**
 * UpdateWork (api.md section 6). Omitted fields keep their value. Only posterKey may be set to null
 * (removes the poster). kind, status and genreIds are read-only here; genres are replaced through
 * PUT genres.
 */
public record UpdateWorkRequest(
    String title,
    String synopsis,
    LocalDate releaseDate,
    boolean posterKeyPresent,
    String posterKey) {
  private static final Set<String> PROPERTIES =
      Set.of("title", "synopsis", "releaseDate", "posterKey");
  private static final Set<String> READ_ONLY =
      Set.of("id", "kind", "status", "genreIds", "genres", "seasons", "movieVideo");

  public static UpdateWorkRequest from(JsonNode body) {
    JsonFields fields =
        JsonFields.object(body, PROPERTIES, READ_ONLY)
            .rejectNull("title")
            .rejectNull("synopsis")
            .rejectNull("releaseDate");
    if (fields.isEmpty()) {
      fields.reject("body", "변경할 필드가 하나 이상 필요합니다.");
    }
    UpdateWorkRequest request =
        new UpdateWorkRequest(
            fields.trimmedText("title", CreateWorkRequest.MAX_TITLE),
            fields.content("synopsis", CreateWorkRequest.MAX_SYNOPSIS),
            fields.date("releaseDate"),
            fields.has("posterKey"),
            fields.storageKey("posterKey"));
    fields.validate();
    return request;
  }
}
