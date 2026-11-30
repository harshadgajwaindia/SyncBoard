package com.backend.SyncBoard.board.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.backend.SyncBoard.board.entity.BoardEventRecord;

public interface BoardEventRecordRepository extends JpaRepository<BoardEventRecord, UUID> {
    List<BoardEventRecord> findTop100ByBoardIdAndSequenceNumberGreaterThanOrderBySequenceNumberAsc(
            UUID boardId, long sequenceNumber);
    Optional<BoardEventRecord> findTopByBoardIdOrderBySequenceNumberDesc(UUID boardId);
}
