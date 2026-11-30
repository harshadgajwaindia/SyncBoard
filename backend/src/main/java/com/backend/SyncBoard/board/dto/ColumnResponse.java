package com.backend.SyncBoard.board.dto;

import java.util.UUID;

public record ColumnResponse(UUID id, String name, int position) {}
