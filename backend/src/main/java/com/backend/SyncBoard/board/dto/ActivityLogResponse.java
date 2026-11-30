package com.backend.SyncBoard.board.dto;

import java.time.Instant;
import java.util.UUID;

import com.backend.SyncBoard.board.entity.ActivityType;

public record ActivityLogResponse(
        UUID id,
        UUID actorId,
        String actorName,
        ActivityType type,
        String description,
        Instant createdAt) {}
