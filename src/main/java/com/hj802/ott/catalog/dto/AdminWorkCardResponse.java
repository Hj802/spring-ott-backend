package com.hj802.ott.catalog.dto;

import com.hj802.ott.catalog.entity.PublicationStatus;
import com.hj802.ott.catalog.entity.WorkKind;
import java.time.LocalDate;

/** WorkCard plus the real status and release date (api.md section 6). */
public record AdminWorkCardResponse(
    Long id,
    String title,
    String posterUrl,
    WorkKind kind,
    PublicationStatus status,
    LocalDate releaseDate) {}
