package com.backend.SyncBoard.board.dto;

import java.util.UUID;

import com.backend.SyncBoard.board.entity.BoardRole;

public record BoardMemberResponse(UUID id, UUID userId, String email, String displayName, BoardRole role) {}
