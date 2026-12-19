package com.hj802.ott.progress.dto;

import com.hj802.ott.global.exception.ApiError;
import com.hj802.ott.global.exception.ApiException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import tools.jackson.databind.JsonNode;

/**
 * {@code {"positionSeconds": 725, "expectedVersion": 3}}. Both properties are required, but {@code
 * expectedVersion} may be an explicit {@code null} for the first save. A plain record cannot tell
 * "missing" from "null", so the JSON tree is checked directly.
 */
public record SaveProgressRequest(int positionSeconds, Long expectedVersion) {
  private static final Set<String> PROPERTIES = Set.of("positionSeconds", "expectedVersion");

  public static SaveProgressRequest from(JsonNode body) {
    List<ApiError.FieldError> errors = new ArrayList<>();
    if (body == null || !body.isObject()) {
      throw ApiException.invalid(List.of(new ApiError.FieldError("body", "JSON 객체여야 합니다.")));
    }
    for (String name : body.propertyNames()) {
      if (!PROPERTIES.contains(name)) {
        errors.add(new ApiError.FieldError(name, "지원하지 않는 필드입니다."));
      }
    }
    JsonNode position = body.get("positionSeconds");
    if (position == null || position.isNull()) {
      errors.add(new ApiError.FieldError("positionSeconds", "필수입니다."));
    } else if (!position.isIntegralNumber()
        || !position.canConvertToInt()
        || position.intValue() < 0) {
      errors.add(new ApiError.FieldError("positionSeconds", "0 이상의 정수 초여야 합니다."));
    }
    JsonNode version = body.get("expectedVersion");
    if (version == null) {
      errors.add(new ApiError.FieldError("expectedVersion", "필수입니다. 첫 저장은 null입니다."));
    } else if (!version.isNull()
        && (!version.isIntegralNumber()
            || !version.canConvertToLong()
            || version.longValue() < 0)) {
      errors.add(new ApiError.FieldError("expectedVersion", "null 또는 0 이상의 정수여야 합니다."));
    }
    if (!errors.isEmpty()) {
      throw ApiException.invalid(errors);
    }
    return new SaveProgressRequest(
        position.intValue(), version.isNull() ? null : version.longValue());
  }
}
