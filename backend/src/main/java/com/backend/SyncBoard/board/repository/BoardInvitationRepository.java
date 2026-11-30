package com.backend.SyncBoard.board.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.backend.SyncBoard.board.entity.BoardInvitation;

public interface BoardInvitationRepository extends JpaRepository<BoardInvitation, UUID> {
    Optional<BoardInvitation> findByToken(String token);
    List<BoardInvitation> findByBoardIdOrderByCreatedAtDesc(UUID boardId);
}
