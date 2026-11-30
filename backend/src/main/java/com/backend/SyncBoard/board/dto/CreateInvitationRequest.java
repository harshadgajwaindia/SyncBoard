package com.backend.SyncBoard.board.dto;

import com.backend.SyncBoard.board.entity.BoardRole;

import jakarta.validation.constraints.NotNull;

public record CreateInvitationRequest(@NotNull BoardRole role) {}
