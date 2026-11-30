package com.backend.SyncBoard.board.dto;

import java.util.UUID;

public record PresenceResponse(UUID userId, String displayName, int sessionCount) {}
