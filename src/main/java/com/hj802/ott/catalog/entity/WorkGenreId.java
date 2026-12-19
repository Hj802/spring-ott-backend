package com.hj802.ott.catalog.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;

/** Composite primary key (work_id, genre_id). JPA requires value equality for identifiers. */
@Embeddable
public class WorkGenreId implements Serializable {
  private static final long serialVersionUID = 1L;

  @Column(nullable = false)
  private Long workId;

  @Column(nullable = false)
  private Long genreId;

  protected WorkGenreId() {}

  public WorkGenreId(long workId, long genreId) {
    this.workId = workId;
    this.genreId = genreId;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof WorkGenreId that
        && Objects.equals(workId, that.workId)
        && Objects.equals(genreId, that.genreId);
  }

  @Override
  public int hashCode() {
    return Objects.hash(workId, genreId);
  }
}
