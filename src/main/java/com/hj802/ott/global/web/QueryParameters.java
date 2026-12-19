package com.hj802.ott.global.web;

import com.hj802.ott.global.exception.ApiError;
import com.hj802.ott.global.exception.ApiException;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.util.MultiValueMap;

/**
 * Strict query string reader for the API contract: unknown or repeated names, empty numbers and
 * out-of-range values are collected as field errors and reported together by {@link #validate()}.
 */
public final class QueryParameters {
  private static final Pattern INTEGER = Pattern.compile("-?[0-9]+");
  private static final int MAX_PAGE_SIZE = 100;
  private static final int DEFAULT_PAGE_SIZE = 20;

  private final MultiValueMap<String, String> values;
  private final List<ApiError.FieldError> errors = new ArrayList<>();

  private QueryParameters(MultiValueMap<String, String> values) {
    this.values = values;
  }

  public static QueryParameters of(MultiValueMap<String, String> values, Set<String> allowed) {
    QueryParameters parameters = new QueryParameters(values);
    values.forEach(
        (name, list) -> {
          if (!allowed.contains(name)) {
            parameters.reject(name, "지원하지 않는 조회 인자입니다.");
          } else if (list.size() > 1) {
            parameters.reject(name, "한 번만 보낼 수 있습니다.");
          }
        });
    return parameters;
  }

  public PageQuery page() {
    int page = integer("page", 0, Integer.MAX_VALUE, 0);
    int size = integer("size", 1, MAX_PAGE_SIZE, DEFAULT_PAGE_SIZE);
    return new PageQuery(page, size);
  }

  /** Returns the default when absent; records an error and returns the default when invalid. */
  public int integer(String name, int min, int max, int defaultValue) {
    Integer value = optionalInteger(name, min, max);
    return value == null ? defaultValue : value;
  }

  public Integer optionalInteger(String name, int min, int max) {
    BigInteger value = number(name, BigInteger.valueOf(min), BigInteger.valueOf(max));
    return value == null ? null : value.intValueExact();
  }

  /** Positive BIGINT identifier. */
  public Long optionalId(String name) {
    BigInteger value = number(name, BigInteger.ONE, BigInteger.valueOf(Long.MAX_VALUE));
    return value == null ? null : value.longValueExact();
  }

  /** Trimmed text whose length is counted in Unicode code points. */
  public String optionalText(String name, int maxLength) {
    String raw = single(name);
    if (raw == null) {
      return null;
    }
    String text = raw.strip();
    int length = text.codePointCount(0, text.length());
    if (length < 1 || length > maxLength) {
      reject(name, "앞뒤 공백을 제외하고 1~" + maxLength + "자여야 합니다.");
      return null;
    }
    return text;
  }

  /** Exact, case-sensitive enum constant name. */
  public <E extends Enum<E>> E optionalEnum(String name, Class<E> type) {
    String raw = single(name);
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

  public void validate() {
    if (!errors.isEmpty()) {
      throw ApiException.invalid(errors);
    }
  }

  private BigInteger number(String name, BigInteger min, BigInteger max) {
    String raw = single(name);
    if (raw == null) {
      return null;
    }
    if (INTEGER.matcher(raw).matches()) {
      BigInteger value = new BigInteger(raw);
      if (value.compareTo(min) >= 0 && value.compareTo(max) <= 0) {
        return value;
      }
    }
    reject(name, min + "~" + max + "의 정수여야 합니다.");
    return null;
  }

  /** Repeated values were already rejected in {@link #of}; only the first is inspected. */
  private String single(String name) {
    List<String> list = values.get(name);
    return list == null || list.isEmpty() || list.size() > 1 ? null : list.getFirst();
  }

  private void reject(String name, String message) {
    errors.add(new ApiError.FieldError(name, message));
  }
}
