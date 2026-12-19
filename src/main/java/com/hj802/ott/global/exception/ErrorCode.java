package com.hj802.ott.global.exception;

import org.springframework.http.HttpStatus;

/** API error codes from docs/design/api.md. Add a code when a feature starts using it. */
public enum ErrorCode {
  INVALID_REQUEST(HttpStatus.BAD_REQUEST, "요청 값을 확인해 주세요."),
  AUTHENTICATION_REQUIRED(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다."),
  INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "아이디 또는 비밀번호가 올바르지 않습니다."),
  FORBIDDEN(HttpStatus.FORBIDDEN, "접근 권한이 없습니다."),
  CSRF_INVALID(HttpStatus.FORBIDDEN, "보안 토큰이 없거나 만료되었습니다. 토큰을 다시 받아 주세요."),
  NOT_FOUND(HttpStatus.NOT_FOUND, "요청한 자원을 찾을 수 없습니다."),
  METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "허용되지 않는 요청 방식입니다."),
  USERNAME_TAKEN(HttpStatus.CONFLICT, "이미 사용 중인 아이디입니다."),
  GENRE_NAME_TAKEN(HttpStatus.CONFLICT, "이미 있는 장르 이름입니다."),
  INVALID_STATE(HttpStatus.CONFLICT, "현재 상태에서는 처리할 수 없습니다. 최신 상태를 확인해 주세요."),
  RESOURCE_IN_USE(HttpStatus.CONFLICT, "연결된 데이터가 있어 삭제할 수 없습니다."),
  ALREADY_AUTHENTICATED(HttpStatus.CONFLICT, "이미 로그인되어 있습니다."),
  PROGRESS_CONFLICT(HttpStatus.CONFLICT, "다른 기기나 요청에서 먼저 저장된 위치가 있습니다. 최신 위치를 확인해 주세요."),
  UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "application/json 형식으로 보내 주세요."),
  INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "일시적인 오류가 발생했습니다."),
  DEPENDENCY_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "잠시 후 다시 시도해 주세요.");

  private final HttpStatus status;
  private final String message;

  ErrorCode(HttpStatus status, String message) {
    this.status = status;
    this.message = message;
  }

  public HttpStatus status() {
    return status;
  }

  public String message() {
    return message;
  }
}
