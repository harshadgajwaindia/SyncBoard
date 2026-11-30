package com.backend.SyncBoard.board.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.backend.SyncBoard.board.entity.Board;

public interface BoardRepository extends JpaRepository<Board, UUID> {
    @Query("""
            select b from Board b
            where b.owner.id = :userId
               or exists (select m from BoardMember m where m.board = b and m.user.id = :userId)
            order by b.updatedAt desc
            """)
    List<Board> findAccessibleBoards(@Param("userId") UUID userId);
}
