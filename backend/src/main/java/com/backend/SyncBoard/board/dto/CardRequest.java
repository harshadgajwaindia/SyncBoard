package com.backend.SyncBoard.board.dto;

import com.backend.SyncBoard.board.entity.CardPriority;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CardRequest(
        @NotBlank @Size(max = 160) String title,
        @Size(max = 4000) String description,
        CardPriority priority) {}
