package com.hj802.ott.catalog.dto;

import com.hj802.ott.catalog.entity.WorkKind;
import java.time.LocalDate;
import java.util.List;

/**
 * Work detail. A movie has {@code seasons = []} and its published main video; a series has {@code
 * movieVideo = null} and only seasons that currently have a published episode.
 */
public record WorkDetailResponse(
    Long id,
    String title,
    WorkKind kind,
    String synopsis,
    String posterUrl,
    LocalDate releaseDate,
    List<GenreResponse> genres,
    List<SeasonSummaryResponse> seasons,
    MovieVideoResponse movieVideo) {}
