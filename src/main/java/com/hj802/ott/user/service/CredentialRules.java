package com.hj802.ott.user.service;

import com.hj802.ott.global.exception.ApiError;
import com.hj802.ott.global.exception.ApiException;
import com.hj802.ott.user.dto.CredentialsRequest;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Credential format shared by sign-up and login (docs/design/api.md section 3). */
final class CredentialRules {
  private static final Pattern USERNAME = Pattern.compile("[a-z0-9_]{3,50}");
  private static final int MIN_PASSWORD_CODE_POINTS = 15;
  private static final int MAX_PASSWORD_UTF8_BYTES = 72;

  private CredentialRules() {}

  /** Returns the normalized username or throws INVALID_REQUEST with every field error. */
  static String validate(CredentialsRequest request) {
    List<ApiError.FieldError> errors = new ArrayList<>();
    String username = normalizeUsername(request.username());
    if (request.username() == null) {
      errors.add(new ApiError.FieldError("username", "필수입니다."));
    } else if (!USERNAME.matcher(username).matches()) {
      errors.add(new ApiError.FieldError("username", "영문 소문자·숫자·밑줄 3~50자여야 합니다."));
    }
    String passwordError = passwordError(request.password());
    if (passwordError != null) {
      errors.add(new ApiError.FieldError("password", passwordError));
    }
    if (!errors.isEmpty()) {
      throw ApiException.invalid(errors);
    }
    return username;
  }

  /**
   * Trims, then lowercases ASCII letters only. {@code toLowerCase} is avoided because characters
   * such as the Kelvin sign would otherwise become ASCII letters and pass the pattern.
   */
  private static String normalizeUsername(String raw) {
    if (raw == null) {
      return null;
    }
    StringBuilder normalized = new StringBuilder();
    raw.strip()
        .codePoints()
        .map(c -> c >= 'A' && c <= 'Z' ? c + ('a' - 'A') : c)
        .forEach(normalized::appendCodePoint);
    return normalized.toString();
  }

  /** The password is never trimmed, normalized or truncated. */
  private static String passwordError(String password) {
    if (password == null) {
      return "필수입니다.";
    }
    if (password.indexOf('\0') >= 0) {
      return "NUL 문자는 사용할 수 없습니다.";
    }
    if (!StandardCharsets.UTF_8.newEncoder().canEncode(password)) {
      return "올바른 유니코드 문자만 사용할 수 있습니다.";
    }
    if (password.codePointCount(0, password.length()) < MIN_PASSWORD_CODE_POINTS) {
      return MIN_PASSWORD_CODE_POINTS + "자 이상이어야 합니다.";
    }
    if (password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_UTF8_BYTES) {
      return "UTF-8 기준 " + MAX_PASSWORD_UTF8_BYTES + "바이트 이하여야 합니다.";
    }
    return null;
  }
}
