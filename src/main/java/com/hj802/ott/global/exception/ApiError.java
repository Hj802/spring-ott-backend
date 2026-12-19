package com.hj802.ott.global.exception;

import java.util.List;
import java.util.UUID;

/** Common error body. {@code current} is only filled by the watch progress conflict response. */
public record ApiError(
    String code, String message, List<FieldError> errors, Object current, String traceId) {

  public record FieldError(String field, String message) {}

  public static ApiError of(ErrorCode code, List<FieldError> errors) {
    return of(code, errors, null);
  }

  public static ApiError of(ErrorCode code, List<FieldError> errors, Object current) {
    return new ApiError(
        code.name(), code.message(), List.copyOf(errors), current, UUID.randomUUID().toString());
  }
}
