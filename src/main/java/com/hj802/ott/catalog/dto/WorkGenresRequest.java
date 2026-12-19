package com.hj802.ott.catalog.dto;

import com.hj802.ott.global.web.JsonFields;
import java.util.List;
import java.util.Set;
import tools.jackson.databind.JsonNode;

/** {@code {"genreIds": [3, 7]}}: the full new set of linked genres; an empty array unlinks all. */
public record WorkGenresRequest(List<Long> genreIds) {
  public static WorkGenresRequest from(JsonNode body) {
    JsonFields fields = JsonFields.object(body, Set.of("genreIds")).require("genreIds");
    WorkGenresRequest request =
        new WorkGenresRequest(fields.distinctIds("genreIds", CreateWorkRequest.MAX_GENRES));
    fields.validate();
    return request;
  }
}
