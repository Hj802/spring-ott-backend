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
import java.time.LocalDate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Movie or series. Reads use Querydsl projections; the entity is loaded only to change a work under
 * a row lock. {@code created_at}/{@code updated_at} are set by MySQL (DEFAULT and ON UPDATE), so
 * they are mapped read-only.
 */
@Entity
@Table(name = "works")
public class Work {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Enumerated(EnumType.STRING)
  @JdbcTypeCode(SqlTypes.VARCHAR)
  @Column(nullable = false, length = 10, updatable = false)
  private WorkKind kind;

  @Column(nullable = false, length = 200)
  private String title;

  @Column(nullable = false, columnDefinition = "text")
  private String synopsis;

  @Column(length = 512)
  private String posterKey;

  @Column(nullable = false)
  private LocalDate releaseDate;

  @Enumerated(EnumType.STRING)
  @JdbcTypeCode(SqlTypes.VARCHAR)
  @Column(nullable = false, length = 12)
  private PublicationStatus status;

  @Column(insertable = false, updatable = false)
  private Instant createdAt;

  @Column(insertable = false, updatable = false)
  private Instant updatedAt;

  protected Work() {}

  /** Every work starts as DRAFT (api.md section 6); kind never changes afterwards. */
  public static Work draft(
      WorkKind kind, String title, String synopsis, String posterKey, LocalDate releaseDate) {
    Work work = new Work();
    work.kind = kind;
    work.title = title;
    work.synopsis = synopsis;
    work.posterKey = posterKey;
    work.releaseDate = releaseDate;
    work.status = PublicationStatus.DRAFT;
    return work;
  }

  public void changeTitle(String title) {
    this.title = title;
  }

  public void changeSynopsis(String synopsis) {
    this.synopsis = synopsis;
  }

  public void changeReleaseDate(LocalDate releaseDate) {
    this.releaseDate = releaseDate;
  }

  /** Null removes the poster; the default poster is shown instead. */
  public void changePosterKey(String posterKey) {
    this.posterKey = posterKey;
  }

  public Long getId() {
    return id;
  }

  public PublicationStatus getStatus() {
    return status;
  }
}
