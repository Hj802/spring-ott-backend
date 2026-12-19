package com.hj802.ott.progress.entity;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Latest position of one user in one video. {@code version} is maintained by explicit conditional
 * UPDATEs (expectedVersion contract), not by JPA {@code @Version}, so it is mapped as a plain
 * column.
 */
@Entity
@Table(name = "watch_progress")
public class WatchProgress {
  @EmbeddedId private WatchProgressId id;

  @Column(nullable = false)
  private Integer positionSeconds;

  @Column(nullable = false)
  private Instant lastWatchedAt;

  @Column(nullable = false)
  private Long version;

  protected WatchProgress() {}
}
