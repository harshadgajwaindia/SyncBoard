package com.backend.SyncBoard.board.dto;

import java.util.List;
import java.util.UUID;

public record KanbanColumnResponse(UUID id, String name, int position, List<CardResponse> cards) {}
