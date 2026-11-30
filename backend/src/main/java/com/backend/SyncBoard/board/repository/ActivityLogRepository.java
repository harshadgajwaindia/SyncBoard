package com.backend.SyncBoard.board.repository;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import com.backend.SyncBoard.board.entity.ActivityLog;

public interface ActivityLogRepository extends JpaRepository<ActivityLog, UUID> {
    Page<ActivityLog> findByBoardIdOrderByCreatedAtDesc(UUID boardId, Pageable pageable);
}
