package com.backend.SyncBoard.board.dto;

import java.time.Instant;
import java.util.UUID;

public record BoardEvent(
        String eventId,
        UUID boardId,
        long sequence,
        BoardEventType type,
        Instant occurredAt,
        ColumnEventPayload column,
        CardEventPayload card,
        UUID[] columnIds) {

    public enum BoardEventType {
        COLUMN_CREATED,
        COLUMN_UPDATED,
        COLUMN_DELETED,
        COLUMNS_REORDERED,
        CARD_CREATED,
        CARD_UPDATED,
        CARD_MOVED,
        CARD_DELETED,
        MEMBER_ROLE_CHANGED
    }

    public record ColumnEventPayload(UUID id, String name, int position) {}

    public record CardEventPayload(
            UUID id,
            UUID columnId,
            String title,
            String description,
            String priority,
            int position) {}
}
