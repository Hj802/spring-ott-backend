package com.hj802.ott.catalog.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/**
 * Series season. The parent is referenced by ID instead of a JPA association so reads are explicit
 * Querydsl queries and cannot trigger lazy loading per row.
 */
@Entity
@Table(name = "seasons")
public class Season {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false)
  private Long workId;

  @Column(nullable = false)
  private Short seasonNumber;

  @Column(nullable = false, length = 200)
  private String title;

  @Column(columnDefinition = "text")
  private String synopsis;

  private LocalDate releaseDate;

  protected Season() {}
}
