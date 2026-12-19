package com.hj802.ott.catalog.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Playable movie or episode. A movie has no season and no episode number; an episode has both (DB
 * CHECK). Parents are referenced by ID, as in {@link Season}.
 */
@Entity
@Table(name = "videos")
public class Video {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false)
  private Long workId;

  private Long seasonId;

  private Short episodeNumber;

  @Column(nullable = false, length = 200)
  private String title;

  @Column(nullable = false)
  private Integer durationSeconds;

  @Column(nullable = false, length = 512)
  private String storageKey;

  @Enumerated(EnumType.STRING)
  @JdbcTypeCode(SqlTypes.VARCHAR)
  @Column(nullable = false, length = 12)
  private PublicationStatus status;

  @Column(insertable = false, updatable = false)
  private Instant createdAt;

  @Column(insertable = false, updatable = false)
  private Instant updatedAt;

  protected Video() {}
}
