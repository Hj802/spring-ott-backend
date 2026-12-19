package com.hj802.ott.catalog.dto;

import com.hj802.ott.catalog.entity.WorkKind;

public record WorkCardResponse(Long id, String title, String posterUrl, WorkKind kind) {}
