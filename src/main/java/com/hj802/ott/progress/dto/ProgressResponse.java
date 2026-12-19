package com.hj802.ott.progress.dto;

/** Saved position. Also the {@code current} body of a PROGRESS_CONFLICT error. */
public record ProgressResponse(Long videoId, Integer positionSeconds, Long version) {}
