package com.hj802.ott.catalog.dto;

import com.hj802.ott.catalog.entity.WorkKind;

/** Optional AND filters of the work list; a null field means "no condition". */
public record WorkSearchCondition(String q, Long genreId, Integer year, WorkKind kind) {}
