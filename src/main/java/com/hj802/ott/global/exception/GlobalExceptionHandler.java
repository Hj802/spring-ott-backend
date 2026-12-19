package com.hj802.ott.global.exception;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/** Maps controller exceptions to the API error contract without exposing internal details. */
@RestControllerAdvice
public class GlobalExceptionHandler {
  private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

  @ExceptionHandler(ApiException.class)
  ResponseEntity<ApiError> handleApi(ApiException exception) {
    ErrorCode code = exception.errorCode();
    return ResponseEntity.status(code.status())
        .body(ApiError.of(code, exception.errors(), exception.current()));
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  ResponseEntity<ApiError> handleUnreadable() {
    return respond(ErrorCode.INVALID_REQUEST, List.of());
  }

  @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
  ResponseEntity<ApiError> handleMediaType() {
    return respond(ErrorCode.UNSUPPORTED_MEDIA_TYPE, List.of());
  }

  @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
  ResponseEntity<ApiError> handleMethod() {
    return respond(ErrorCode.METHOD_NOT_ALLOWED, List.of());
  }

  @ExceptionHandler(NoResourceFoundException.class)
  ResponseEntity<ApiError> handleNoResource() {
    return respond(ErrorCode.NOT_FOUND, List.of());
  }

  @ExceptionHandler({
    DataAccessResourceFailureException.class,
    CannotCreateTransactionException.class
  })
  ResponseEntity<ApiError> handleDependency(Exception exception) {
    ApiError error = ApiError.of(ErrorCode.DEPENDENCY_UNAVAILABLE, List.of());
    log.warn("Dependency unavailable traceId={}", error.traceId(), exception);
    return ResponseEntity.status(ErrorCode.DEPENDENCY_UNAVAILABLE.status()).body(error);
  }

  @ExceptionHandler(Exception.class)
  ResponseEntity<ApiError> handleUnexpected(Exception exception) {
    if (exception instanceof ErrorResponse response
        && response.getStatusCode().is4xxClientError()) {
      ApiError error = ApiError.of(ErrorCode.INVALID_REQUEST, List.of());
      return ResponseEntity.status(response.getStatusCode()).body(error);
    }
    ApiError error = ApiError.of(ErrorCode.INTERNAL_ERROR, List.of());
    log.error("Unexpected error traceId={}", error.traceId(), exception);
    return ResponseEntity.status(ErrorCode.INTERNAL_ERROR.status()).body(error);
  }

  private static ResponseEntity<ApiError> respond(
      ErrorCode code, List<ApiError.FieldError> errors) {
    return ResponseEntity.status(code.status()).body(ApiError.of(code, errors));
  }
}
