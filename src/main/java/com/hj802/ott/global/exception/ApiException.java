package com.hj802.ott.global.exception;

import java.util.List;

/** Business or request error that maps to a documented API error code. */
public class ApiException extends RuntimeException {
  private static final long serialVersionUID = 1L;

  private final ErrorCode errorCode;
  private final transient List<ApiError.FieldError> errors;
  private final transient Object current;

  public ApiException(ErrorCode errorCode) {
    this(errorCode, List.of());
  }

  public ApiException(ErrorCode errorCode, List<ApiError.FieldError> errors) {
    this(errorCode, errors, null);
  }

  private ApiException(ErrorCode errorCode, List<ApiError.FieldError> errors, Object current) {
    super(errorCode.name());
    this.errorCode = errorCode;
    this.errors = List.copyOf(errors);
    this.current = current;
  }

  /** Conflict whose body carries the latest state (null when there is none). */
  public static ApiException conflict(ErrorCode errorCode, Object current) {
    return new ApiException(errorCode, List.of(), current);
  }

  public static ApiException invalid(List<ApiError.FieldError> errors) {
    return new ApiException(ErrorCode.INVALID_REQUEST, errors);
  }

  public ErrorCode errorCode() {
    return errorCode;
  }

  public List<ApiError.FieldError> errors() {
    return errors;
  }

  public Object current() {
    return current;
  }
}
