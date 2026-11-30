package com.backend.SyncBoard.board.repository;

import java.util.List;
import java.util.Collection;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.backend.SyncBoard.board.entity.Card;

public interface CardRepository extends JpaRepository<Card, UUID> {
    List<Card> findByColumnIdOrderByPositionAsc(UUID columnId);
    List<Card> findByColumnIdInOrderByColumnIdAscPositionAsc(Collection<UUID> columnIds);
}
