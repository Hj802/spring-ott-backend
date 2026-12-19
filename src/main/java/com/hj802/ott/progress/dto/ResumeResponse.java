package com.hj802.ott.progress.dto;

/** Where to resume. Without a record: position 0 and {@code version = null} (first save). */
public record ResumeResponse(Integer positionSeconds, Long version) {
  public static final ResumeResponse START = new ResumeResponse(0, null);
}
