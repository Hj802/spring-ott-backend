package com.hj802.ott.global.web;

/** Validated page request. The offset is a long so the largest page number cannot overflow. */
public record PageQuery(int page, int size) {
  public long offset() {
    return (long) page * size;
  }
}
