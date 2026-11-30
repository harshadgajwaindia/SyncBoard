package com.backend.SyncBoard.board.dto;

import java.util.List;

public record KanbanBoardResponse(BoardResponse board, List<KanbanColumnResponse> columns,
                                  long lastEventSequence) {}
