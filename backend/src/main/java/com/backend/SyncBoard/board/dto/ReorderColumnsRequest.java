package com.backend.SyncBoard.board.dto;

import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotNull;

public record ReorderColumnsRequest(@NotNull List<UUID> columnIds) {}
