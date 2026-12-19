package com.hj802.ott.catalog.dto;

import com.hj802.ott.catalog.entity.PublicationStatus;

/** 201 body of admin create APIs: {@code {id, status}}. The status of a new resource is DRAFT. */
public record AdminCreatedResponse(Long id, PublicationStatus status) {}
