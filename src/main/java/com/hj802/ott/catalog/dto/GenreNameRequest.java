package com.hj802.ott.catalog.dto;

import com.hj802.ott.global.web.JsonFields;
import java.util.Set;
import tools.jackson.databind.JsonNode;

/** {@code {"name": "드라마"}} for genre create and rename; stored trimmed, 1~50 code points. */
public record GenreNameRequest(String name) {
  private static final int MAX_NAME = 50;

  public static GenreNameRequest from(JsonNode body) {
    JsonFields fields = JsonFields.object(body, Set.of("name"), Set.of("id")).require("name");
    GenreNameRequest request = new GenreNameRequest(fields.trimmedText("name", MAX_NAME));
    fields.validate();
    return request;
  }
}
