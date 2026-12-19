package com.hj802.ott.user.dto;

import com.hj802.ott.user.entity.UserRole;

public record UserResponse(Long id, String username, UserRole role) {}
