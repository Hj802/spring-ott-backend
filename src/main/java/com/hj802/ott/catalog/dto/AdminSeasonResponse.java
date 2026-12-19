package com.hj802.ott.catalog.dto;

import java.time.LocalDate;

public record AdminSeasonResponse(
    Long id,
    Long workId,
    Short seasonNumber,
    String title,
    String synopsis,
    LocalDate releaseDate) {}
