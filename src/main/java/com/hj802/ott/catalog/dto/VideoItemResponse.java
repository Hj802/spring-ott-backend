package com.hj802.ott.catalog.dto;

public record VideoItemResponse(
    Long id, Short episodeNumber, String title, Integer durationSeconds) {}
