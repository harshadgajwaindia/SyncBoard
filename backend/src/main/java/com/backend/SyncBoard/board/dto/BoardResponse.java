package com.backend.SyncBoard.board.dto;

import java.time.Instant;
import java.util.UUID;

import com.backend.SyncBoard.board.entity.BoardRole;
import com.backend.SyncBoard.board.entity.BoardVisibility;

public record BoardResponse(
        UUID id,
        String name,
        String description,
        BoardVisibility visibility,
        UUID ownerId,
        String ownerName,
        BoardRole role,
        Instant createdAt,
        Instant updatedAt) {}
