package com.hj802.ott.catalog.dto;

/** A video whose work and video are both PUBLISHED, as used by the playback feature. */
public record PlayableVideo(Long id, Integer durationSeconds) {}
