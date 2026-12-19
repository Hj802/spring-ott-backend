package com.hj802.ott.progress.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;

/** Composite primary key (user_id, video_id). */
@Embeddable
public class WatchProgressId implements Serializable {
  private static final long serialVersionUID = 1L;

  @Column(nullable = false)
  private Long userId;

  @Column(nullable = false)
  private Long videoId;

  protected WatchProgressId() {}

  @Override
  public boolean equals(Object other) {
    return other instanceof WatchProgressId that
        && Objects.equals(userId, that.userId)
        && Objects.equals(videoId, that.videoId);
  }

  @Override
  public int hashCode() {
    return Objects.hash(userId, videoId);
  }
}
