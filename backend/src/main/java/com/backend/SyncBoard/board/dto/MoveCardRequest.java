package com.backend.SyncBoard.board.dto;

import java.util.UUID;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record MoveCardRequest(
        @NotNull UUID targetColumnId,
        @Min(0) int targetPosition) {}
