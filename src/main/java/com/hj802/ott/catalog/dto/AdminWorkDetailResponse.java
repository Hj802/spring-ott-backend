package com.hj802.ott.catalog.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.hj802.ott.catalog.entity.PublicationStatus;
import com.hj802.ott.catalog.entity.WorkKind;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Admin work detail (api.md section 6): children of every status, seasons in number order, the
 * movie video when there is one. Episodes are listed per season separately.
 */
public record AdminWorkDetailResponse(
    Long id,
    WorkKind kind,
    String title,
    String synopsis,
    String posterKey,
    String posterUrl,
    LocalDate releaseDate,
    PublicationStatus status,
    List<GenreResponse> genres,
    List<AdminSeasonResponse> seasons,
    AdminVideoResponse movieVideo,
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss.SSSSSS'Z'", timezone = "UTC") Instant createdAt,
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss.SSSSSS'Z'", timezone = "UTC") Instant updatedAt) {}
