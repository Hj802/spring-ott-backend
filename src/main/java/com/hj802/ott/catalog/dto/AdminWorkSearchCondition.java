package com.hj802.ott.catalog.dto;

import com.hj802.ott.catalog.entity.PublicationStatus;

/** The public list filters plus an optional status; a null status means every status. */
public record AdminWorkSearchCondition(WorkSearchCondition filters, PublicationStatus status) {}
