package com.backend.SyncBoard.board.dto;

import com.backend.SyncBoard.board.entity.BoardRole;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record AddBoardMemberRequest(
        @NotBlank @Email String email,
        @NotNull BoardRole role) {}
