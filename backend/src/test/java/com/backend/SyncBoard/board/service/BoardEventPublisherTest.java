package com.backend.SyncBoard.board.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import com.backend.SyncBoard.board.dto.BoardEvent;
import com.backend.SyncBoard.board.dto.CardResponse;
import com.backend.SyncBoard.board.entity.Board;
import com.backend.SyncBoard.board.entity.BoardEventRecord;
import com.backend.SyncBoard.board.entity.CardPriority;
import com.backend.SyncBoard.board.repository.BoardEventRecordRepository;
import com.backend.SyncBoard.board.repository.BoardRepository;
import com.backend.SyncBoard.config.RedisBoardEventBus;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class BoardEventPublisherTest {
    private final SimpMessagingTemplate messagingTemplate = org.mockito.Mockito.mock(SimpMessagingTemplate.class);
    private final BoardRepository boardRepository = org.mockito.Mockito.mock(BoardRepository.class);
    private final BoardEventRecordRepository eventRepository =
            org.mockito.Mockito.mock(BoardEventRecordRepository.class);
    private final RedisBoardEventBus redisEventBus = org.mockito.Mockito.mock(RedisBoardEventBus.class);

    @AfterEach
    void clearTransactionSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void persistsCompleteEventAndPublishesOnlyAfterCommit() throws Exception {
        UUID boardId = UUID.randomUUID();
        UUID cardId = UUID.randomUUID();
        Board board = new Board();
        when(boardRepository.findById(boardId)).thenReturn(Optional.of(board));
        when(redisEventBus.publish(any(BoardEvent.class))).thenReturn(false);
        BoardEventPublisher publisher = new BoardEventPublisher(
                messagingTemplate, boardRepository, eventRepository, redisEventBus,
                new ObjectMapper().findAndRegisterModules());

        TransactionSynchronizationManager.initSynchronization();
        publisher.publish(boardId, BoardEvent.BoardEventType.CARD_CREATED, null,
                new CardResponse(cardId, UUID.randomUUID(), "Review test coverage",
                        "Publish all event fields", CardPriority.HIGH, 0), null);

        verifyNoInteractions(redisEventBus, messagingTemplate);
        ArgumentCaptor<BoardEventRecord> savedRecord = ArgumentCaptor.forClass(BoardEventRecord.class);
        verify(eventRepository).save(savedRecord.capture());
        assertEquals(1, savedRecord.getValue().getSequenceNumber());
        assertTrue(savedRecord.getValue().getPayload().contains("Review test coverage"));
        assertTrue(savedRecord.getValue().getPayload().contains("Publish all event fields"));

        TransactionSynchronizationManager.getSynchronizations().get(0).afterCommit();

        verify(redisEventBus).publish(any(BoardEvent.class));
        verify(messagingTemplate).convertAndSend(anyString(), any(BoardEvent.class));
    }
}
