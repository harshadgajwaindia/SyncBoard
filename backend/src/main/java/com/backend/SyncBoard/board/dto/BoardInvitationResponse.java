package com.backend.SyncBoard.board.dto;

import java.time.Instant;
import java.util.UUID;

import com.backend.SyncBoard.board.entity.BoardRole;

public record BoardInvitationResponse(
        UUID id,
        UUID boardId,
        String token,
        BoardRole role,
        Instant expiresAt,
        Instant acceptedAt,
        Instant revokedAt,
        Instant createdAt) {}
