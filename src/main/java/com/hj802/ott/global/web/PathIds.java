package com.hj802.ott.global.web;

import com.hj802.ott.global.exception.ApiError;
import com.hj802.ott.global.exception.ApiException;
import java.math.BigInteger;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Path identifiers: a decimal integer from 1 to the BIGINT maximum, otherwise 400 (api.md section
 * 2). Bound as String so overflow and non-numbers produce the contract error, not a 500 or 404.
 */
public final class PathIds {
  private static final Pattern DIGITS = Pattern.compile("[0-9]+");
  private static final BigInteger MAX = BigInteger.valueOf(Long.MAX_VALUE);

  private PathIds() {}

  public static long parse(String name, String raw) {
    if (DIGITS.matcher(raw).matches()) {
      BigInteger value = new BigInteger(raw);
      if (value.signum() > 0 && value.compareTo(MAX) <= 0) {
        return value.longValueExact();
      }
    }
    throw ApiException.invalid(List.of(new ApiError.FieldError(name, "1 이상의 정수 ID여야 합니다.")));
  }
}
