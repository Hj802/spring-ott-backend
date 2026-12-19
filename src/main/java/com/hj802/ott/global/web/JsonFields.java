package com.hj802.ott.global.web;

import com.hj802.ott.global.exception.ApiError;
import com.hj802.ott.global.exception.ApiException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import tools.jackson.databind.JsonNode;

/**
 * Strict reader for one JSON object body (api.md sections 2 and 6). A record cannot tell a missing
 * property from an explicit null, which PATCH needs, so the tree is read directly. Field errors are
 * collected and reported together by {@link #validate()}.
 *
 * <p>Every getter returns null when the property is missing, null or invalid; {@link #require} and
 * {@link #rejectNull} add the presence errors.
 */
public final class JsonFields {
  private static final Pattern DATE = Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}");
  private static final LocalDate MIN_DATE = LocalDate.of(1000, 1, 1);
  private static final LocalDate MAX_DATE = LocalDate.of(9999, 12, 31);

  /**
   * Relative storage key: starts with an ASCII letter or digit, then segments of letters, digits,
   * '_', '-', '.' separated by single slashes. Backslashes, '%', ':' and empty segments cannot
   * match; "." and ".." segments are rejected separately.
   */
  private static final Pattern STORAGE_KEY =
      Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.\\-]*(/[A-Za-z0-9_.\\-]+)*");

  private static final int MAX_STORAGE_KEY_LENGTH = 512;

  private final JsonNode body;
  private final List<ApiError.FieldError> errors = new ArrayList<>();

  private JsonFields(JsonNode body) {
    this.body = body;
  }

  /**
   * Starts reading an object. Properties outside {@code allowed} are errors; names in {@code
   * readOnly} get a message saying they cannot be changed. A non-object body fails at once.
   */
  public static JsonFields object(JsonNode body, Set<String> allowed, Set<String> readOnly) {
    if (body == null || !body.isObject()) {
      throw ApiException.invalid(List.of(new ApiError.FieldError("body", "JSON 객체여야 합니다.")));
    }
    JsonFields fields = new JsonFields(body);
    for (String name : body.propertyNames()) {
      if (readOnly.contains(name)) {
        fields.reject(name, "변경할 수 없는 필드입니다.");
      } else if (!allowed.contains(name)) {
        fields.reject(name, "지원하지 않는 필드입니다.");
      }
    }
    return fields;
  }

  public static JsonFields object(JsonNode body, Set<String> allowed) {
    return object(body, allowed, Set.of());
  }

  public boolean has(String name) {
    return body.has(name);
  }

  public boolean isEmpty() {
    return body.isEmpty();
  }

  /** Required: the property must be present and not null. */
  public JsonFields require(String name) {
    JsonNode node = body.get(name);
    if (node == null || node.isNull()) {
      reject(name, "필수입니다.");
    }
    return this;
  }

  /** For PATCH: the property may be omitted, but a non-nullable column cannot be set to null. */
  public JsonFields rejectNull(String name) {
    JsonNode node = body.get(name);
    if (node != null && node.isNull()) {
      reject(name, "null로 비울 수 없습니다.");
    }
    return this;
  }

  /** Name-like text: trimmed, then 1 to {@code maxLength} code points. */
  public String trimmedText(String name, int maxLength) {
    String raw = string(name);
    if (raw == null) {
      return null;
    }
    String text = raw.strip();
    if (!lengthBetween(text, 1, maxLength)) {
      reject(name, "앞뒤 공백을 제외하고 1~" + maxLength + "자여야 합니다.");
      return null;
    }
    return text;
  }

  /** Long text kept as sent: 1 to {@code maxLength} code points and not only whitespace. */
  public String content(String name, int maxLength) {
    String text = string(name);
    if (text == null) {
      return null;
    }
    if (text.isBlank() || !lengthBetween(text, 1, maxLength)) {
      reject(name, "공백만으로 이루어지지 않은 1~" + maxLength + "자여야 합니다.");
      return null;
    }
    return text;
  }

  /** YYYY-MM-DD real calendar date within the MySQL DATE range. */
  public LocalDate date(String name) {
    String text = string(name);
    if (text == null) {
      return null;
    }
    if (DATE.matcher(text).matches()) {
      try {
        LocalDate date = LocalDate.parse(text, DateTimeFormatter.ISO_LOCAL_DATE);
        if (!date.isBefore(MIN_DATE) && !date.isAfter(MAX_DATE)) {
          return date;
        }
      } catch (DateTimeParseException ignored) {
        // Reported below, like any other invalid date.
      }
    }
    reject(name, "1000-01-01~9999-12-31 범위의 YYYY-MM-DD 날짜여야 합니다.");
    return null;
  }

  /** posterKey/storageKey rule from api.md section 6. */
  public String storageKey(String name) {
    String key = string(name);
    if (key == null) {
      return null;
    }
    boolean valid =
        key.length() <= MAX_STORAGE_KEY_LENGTH
            && STORAGE_KEY.matcher(key).matches()
            && Arrays.stream(key.split("/"))
                .noneMatch(part -> part.equals(".") || part.equals(".."));
    if (!valid) {
      reject(
          name,
          "영숫자로 시작하고 영숫자·_·-·.·/만 쓰는 1~"
              + MAX_STORAGE_KEY_LENGTH
              + "자 상대 경로여야 합니다. 빈 조각과 . / .. 조각은 쓸 수 없습니다.");
      return null;
    }
    return key;
  }

  /** Exact, case-sensitive enum constant name. */
  public <E extends Enum<E>> E enumValue(String name, Class<E> type) {
    String raw = string(name);
    if (raw == null) {
      return null;
    }
    for (E constant : type.getEnumConstants()) {
      if (constant.name().equals(raw)) {
        return constant;
      }
    }
    String names =
        Arrays.stream(type.getEnumConstants()).map(Enum::name).collect(Collectors.joining(", "));
    reject(name, names + " 중 하나여야 합니다.");
    return null;
  }

  /** Array of at most {@code maxSize} distinct positive BIGINT IDs; order is not kept. */
  public List<Long> distinctIds(String name, int maxSize) {
    JsonNode node = body.get(name);
    if (node == null || node.isNull()) {
      return null;
    }
    if (!node.isArray() || node.size() > maxSize) {
      reject(name, "최대 " + maxSize + "개의 ID 배열이어야 합니다.");
      return null;
    }
    Set<Long> ids = new HashSet<>();
    for (JsonNode element : node) {
      if (!element.isIntegralNumber() || !element.canConvertToLong() || element.longValue() < 1) {
        reject(name, "1 이상의 정수 ID만 넣을 수 있습니다.");
        return null;
      }
      if (!ids.add(element.longValue())) {
        reject(name, "같은 ID를 두 번 넣을 수 없습니다.");
        return null;
      }
    }
    return ids.stream().sorted().toList();
  }

  public void reject(String name, String message) {
    errors.add(new ApiError.FieldError(name, message));
  }

  public void validate() {
    if (!errors.isEmpty()) {
      throw ApiException.invalid(errors);
    }
  }

  /**
   * Text value. Numbers and other types are not converted. A lone surrogate (possible through a
   * JSON escape sequence) is rejected because it cannot be stored as utf8mb4.
   */
  private String string(String name) {
    JsonNode node = body.get(name);
    if (node == null || node.isNull()) {
      return null;
    }
    if (!node.isString()) {
      reject(name, "문자열이어야 합니다.");
      return null;
    }
    String text = node.asString();
    if (!StandardCharsets.UTF_8.newEncoder().canEncode(text)) {
      reject(name, "올바른 유니코드 문자만 사용할 수 있습니다.");
      return null;
    }
    return text;
  }

  private static boolean lengthBetween(String text, int min, int max) {
    int length = text.codePointCount(0, text.length());
    return length >= min && length <= max;
  }
}
