package com.hj802.ott.progress.dto;

/** One recently watched video; seasonNumber and episodeNumber are null for a movie. */
public record RecentItemResponse(
    Long videoId,
    Long workId,
    String workTitle,
    String posterUrl,
    String videoTitle,
    Short seasonNumber,
    Short episodeNumber,
    Integer positionSeconds,
    Integer durationSeconds) {}
