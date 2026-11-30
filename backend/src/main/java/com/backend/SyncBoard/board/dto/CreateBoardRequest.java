package com.backend.SyncBoard.board.dto;

import com.backend.SyncBoard.board.entity.BoardVisibility;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateBoardRequest(
        @NotBlank @Size(max = 120) String name,
        @Size(max = 1000) String description,
        BoardVisibility visibility) {}
