package com.hj802.ott.catalog.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Genre defined by an administrator. The name is stored trimmed; uniqueness follows the column
 * collation (utf8mb4_0900_ai_ci, so "Drama" and "drama" are the same name) and is decided by the
 * UNIQUE key, not by a prior SELECT.
 */
@Entity
@Table(name = "genres")
public class Genre {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, length = 50)
  private String name;

  protected Genre() {}

  public static Genre named(String name) {
    Genre genre = new Genre();
    genre.name = name;
    return genre;
  }

  public void rename(String name) {
    this.name = name;
  }

  public Long getId() {
    return id;
  }

  public String getName() {
    return name;
  }
}
