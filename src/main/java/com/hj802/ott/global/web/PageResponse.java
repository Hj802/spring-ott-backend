package com.hj802.ott.global.web;

import java.util.List;
import java.util.function.Function;

/** Page body without a total count. {@code size} is the requested maximum, not the row count. */
public record PageResponse<T>(List<T> items, int page, int size, boolean hasNext) {

  /** Builds a page from up to {@code size + 1} fetched rows; the extra row only sets hasNext. */
  public static <R, T> PageResponse<T> fromLookahead(
      List<R> fetched, PageQuery query, Function<R, T> mapper) {
    boolean hasNext = fetched.size() > query.size();
    List<R> rows = hasNext ? fetched.subList(0, query.size()) : fetched;
    return new PageResponse<>(
        rows.stream().map(mapper).toList(), query.page(), query.size(), hasNext);
  }
}
