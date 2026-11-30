package com.backend.SyncBoard.board.dto;

import java.util.UUID;

import com.backend.SyncBoard.board.entity.CardPriority;

public record CardResponse(
        UUID id,
        UUID columnId,
        String title,
        String description,
        CardPriority priority,
        int position) {}
