package com.hj802.ott.playback.dto;

import com.hj802.ott.progress.dto.ResumeResponse;

public record PlaybackResponse(
    Long videoId, Integer durationSeconds, String playbackUrl, ResumeResponse resume) {}
