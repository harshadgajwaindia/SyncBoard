package com.backend.SyncBoard.board.service;

import java.time.Instant;
import java.util.UUID;

import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.backend.SyncBoard.board.entity.Board;
import com.backend.SyncBoard.board.entity.BoardEventRecord;
import com.backend.SyncBoard.board.repository.BoardEventRecordRepository;
import com.backend.SyncBoard.board.repository.BoardRepository;

import com.backend.SyncBoard.board.dto.BoardEvent;
import com.backend.SyncBoard.board.dto.CardResponse;
import com.backend.SyncBoard.board.dto.ColumnResponse;
import com.backend.SyncBoard.config.RedisBoardEventBus;

@Service
public class BoardEventPublisher {
    private static final Logger logger = LoggerFactory.getLogger(BoardEventPublisher.class);
    private final SimpMessagingTemplate messagingTemplate;
    private final BoardRepository boardRepository;
    private final BoardEventRecordRepository eventRepository;
    private final RedisBoardEventBus redisEventBus;
    private final ObjectMapper objectMapper;

    public BoardEventPublisher(SimpMessagingTemplate messagingTemplate,
                               BoardRepository boardRepository,
                               BoardEventRecordRepository eventRepository,
                               RedisBoardEventBus redisEventBus,
                               ObjectMapper objectMapper) {
        this.messagingTemplate = messagingTemplate;
        this.boardRepository = boardRepository;
        this.eventRepository = eventRepository;
        this.redisEventBus = redisEventBus;
        this.objectMapper = objectMapper;
    }

    public void publish(UUID boardId, BoardEvent.BoardEventType type,
                        ColumnResponse column, CardResponse card, UUID[] columnIds) {
        Board board = boardRepository.findById(boardId).orElseThrow();
        board.setLastEventSequence(board.getLastEventSequence() + 1);
        long sequence = board.getLastEventSequence();
        boardRepository.save(board);

        BoardEvent event = new BoardEvent(
                UUID.randomUUID().toString(),
                boardId,
                sequence,
                type,
                Instant.now(),
                column == null ? null : new BoardEvent.ColumnEventPayload(
                        column.id(), column.name(), column.position()),
                card == null ? null : new BoardEvent.CardEventPayload(
                        card.id(), card.columnId(), card.title(), card.description(),
                        card.priority().name(), card.position()),
                columnIds);
        try {
            BoardEventRecord record = new BoardEventRecord();
            record.setBoardId(boardId);
            record.setSequenceNumber(sequence);
            record.setEventId(event.eventId());
            record.setEventType(type.name());
            record.setPayload(objectMapper.writeValueAsString(event));
            eventRepository.save(record);
        } catch (Exception exception) {
            throw new IllegalStateException("Unable to persist board event", exception);
        }

        Runnable send = () -> {
            boolean forwarded = redisEventBus.publish(event);
            if (!forwarded) {
                if (redisEventBus.isEnabled()) {
                    logger.warn("Redis publish failed; sending board event {} locally for board {}",
                            event.eventId(), boardId);
                }
                messagingTemplate.convertAndSend(
                        "/topic/boards/" + boardId + "/events", event);
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            send.run();
                        }
                    });
        } else {
            send.run();
        }
    }
}
