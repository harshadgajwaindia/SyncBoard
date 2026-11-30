package com.backend.SyncBoard.board.dto;

import java.time.Instant;
import java.util.UUID;

public record BoardEventResponse(
        String eventId,
        UUID boardId,
        long sequence,
        String type,
        Instant occurredAt,
        String payload) {}
