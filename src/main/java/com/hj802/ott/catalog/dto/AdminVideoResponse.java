package com.hj802.ott.catalog.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.hj802.ott.catalog.entity.PublicationStatus;
import java.time.Instant;

/** Admin view of a movie video or episode, including the storage key and real status. */
public record AdminVideoResponse(
    Long id,
    Long workId,
    Long seasonId,
    Short episodeNumber,
    String title,
    Integer durationSeconds,
    String storageKey,
    PublicationStatus status,
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss.SSSSSS'Z'", timezone = "UTC") Instant createdAt,
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss.SSSSSS'Z'", timezone = "UTC") Instant updatedAt) {}
