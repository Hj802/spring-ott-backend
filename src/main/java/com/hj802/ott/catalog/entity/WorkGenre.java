package com.hj802.ott.catalog.entity;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * Work-genre link. Mapped as its own entity so the genre filter can be an EXISTS subquery on this
 * table alone, without joining genres or duplicating work rows.
 */
@Entity
@Table(name = "work_genres")
public class WorkGenre {
  @EmbeddedId private WorkGenreId id;

  protected WorkGenre() {}

  public WorkGenre(long workId, long genreId) {
    this.id = new WorkGenreId(workId, genreId);
  }
}
