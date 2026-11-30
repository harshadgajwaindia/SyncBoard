package com.backend.SyncBoard.auth.dto;

import com.backend.SyncBoard.user.dto.UserResponse;

public record AuthResponse(String accessToken, UserResponse user) {}
