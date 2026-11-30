package com.backend.SyncBoard.board.service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.backend.SyncBoard.board.dto.CardRequest;
import com.backend.SyncBoard.board.dto.CardResponse;
import com.backend.SyncBoard.board.dto.BoardEvent;
import com.backend.SyncBoard.board.dto.BoardEventResponse;
import com.backend.SyncBoard.board.entity.BoardEventRecord;
import com.backend.SyncBoard.board.repository.BoardEventRecordRepository;
import com.backend.SyncBoard.board.repository.ActivityLogRepository;
import com.backend.SyncBoard.board.entity.ActivityLog;
import com.backend.SyncBoard.board.entity.ActivityType;
import com.backend.SyncBoard.board.dto.ColumnRequest;
import com.backend.SyncBoard.board.dto.ColumnResponse;
import com.backend.SyncBoard.board.dto.KanbanBoardResponse;
import com.backend.SyncBoard.board.dto.KanbanColumnResponse;
import com.backend.SyncBoard.board.dto.MoveCardRequest;
import com.backend.SyncBoard.board.dto.ReorderColumnsRequest;
import com.backend.SyncBoard.board.entity.Board;
import com.backend.SyncBoard.board.entity.BoardColumn;
import com.backend.SyncBoard.board.entity.BoardMember;
import com.backend.SyncBoard.board.entity.BoardRole;
import com.backend.SyncBoard.board.entity.BoardVisibility;
import com.backend.SyncBoard.board.entity.Card;
import com.backend.SyncBoard.board.entity.CardPriority;
import com.backend.SyncBoard.board.repository.BoardColumnRepository;
import com.backend.SyncBoard.board.repository.BoardMemberRepository;
import com.backend.SyncBoard.board.repository.BoardRepository;
import com.backend.SyncBoard.board.repository.CardRepository;
import com.backend.SyncBoard.common.exception.ForbiddenException;
import com.backend.SyncBoard.common.exception.ResourceNotFoundException;
import com.backend.SyncBoard.user.entity.User;
import com.backend.SyncBoard.user.repository.UserRepository;

@Service
public class KanbanService {
    private final BoardRepository boardRepository;
    private final BoardMemberRepository boardMemberRepository;
    private final BoardColumnRepository columnRepository;
    private final CardRepository cardRepository;
    private final UserRepository userRepository;
    private final BoardEventPublisher eventPublisher;
    private final BoardEventRecordRepository eventRepository;
    private final ActivityLogRepository activityRepository;

    public KanbanService(BoardRepository boardRepository,
                         BoardMemberRepository boardMemberRepository,
                         BoardColumnRepository columnRepository,
                         CardRepository cardRepository,
                         UserRepository userRepository,
                         BoardEventPublisher eventPublisher,
                         BoardEventRecordRepository eventRepository,
                         ActivityLogRepository activityRepository) {
        this.boardRepository = boardRepository;
        this.boardMemberRepository = boardMemberRepository;
        this.columnRepository = columnRepository;
        this.cardRepository = cardRepository;
        this.userRepository = userRepository;
        this.eventPublisher = eventPublisher;
        this.eventRepository = eventRepository;
        this.activityRepository = activityRepository;
    }

    @Transactional(readOnly = true)
    public KanbanBoardResponse getBoard(UUID boardId) {
        User current = currentUser();
        Board board = findAccessibleBoard(boardId, current);
        List<BoardColumn> boardColumns = columnRepository.findByBoardIdOrderByPositionAsc(boardId);
        List<Card> boardCards = boardColumns.isEmpty()
                ? List.of()
                : cardRepository.findByColumnIdInOrderByColumnIdAscPositionAsc(
                        boardColumns.stream().map(BoardColumn::getId).toList());
        Map<UUID, List<Card>> cardsByColumn = boardCards.stream()
                .collect(Collectors.groupingBy(card -> card.getColumn().getId()));
        List<KanbanColumnResponse> columns = boardColumns.stream()
                .map(column -> new KanbanColumnResponse(
                        column.getId(),
                        column.getName(),
                        column.getPosition(),
                        cardsByColumn.getOrDefault(column.getId(), List.of()).stream()
                                .map(this::toCardResponse)
                                .toList()))
                .toList();
        return new KanbanBoardResponse(toBoardResponse(board, roleFor(board, current)),
                columns, board.getLastEventSequence());
    }

    @Transactional
    public ColumnResponse createColumn(UUID boardId, ColumnRequest request) {
        User current = currentUser();
        Board board = findAccessibleBoard(boardId, current);
        requireWrite(board, current);
        List<BoardColumn> columns = columnRepository.findByBoardIdOrderByPositionAsc(boardId);
        BoardColumn column = new BoardColumn();
        column.setBoard(board);
        column.setName(request.name().trim());
        column.setPosition(columns.size());
        column = columnRepository.save(column);
        ColumnResponse response = toColumnResponse(column);
        eventPublisher.publish(boardId, BoardEvent.BoardEventType.COLUMN_CREATED, response, null, null);
        recordActivity(board, current, ActivityType.COLUMN_CHANGED,
                current.getDisplayName() + " created column " + column.getName());
        return response;
    }

    @Transactional
    public ColumnResponse updateColumn(UUID boardId, UUID columnId, ColumnRequest request) {
        User current = currentUser();
        Board board = findAccessibleBoard(boardId, current);
        requireWrite(board, current);
        BoardColumn column = findColumn(boardId, columnId);
        column.setName(request.name().trim());
        ColumnResponse response = toColumnResponse(columnRepository.save(column));
        eventPublisher.publish(boardId, BoardEvent.BoardEventType.COLUMN_UPDATED, response, null, null);
        recordActivity(board, current, ActivityType.COLUMN_CHANGED,
                current.getDisplayName() + " renamed a column");
        return response;
    }

    @Transactional
    public void deleteColumn(UUID boardId, UUID columnId) {
        User current = currentUser();
        Board board = findAccessibleBoard(boardId, current);
        requireWrite(board, current);
        BoardColumn column = findColumn(boardId, columnId);
        ColumnResponse deleted = toColumnResponse(column);
        cardRepository.findByColumnIdOrderByPositionAsc(columnId).forEach(cardRepository::delete);
        columnRepository.delete(column);
        normalizeColumns(boardId);
        eventPublisher.publish(boardId, BoardEvent.BoardEventType.COLUMN_DELETED, deleted, null, null);
        recordActivity(board, current, ActivityType.COLUMN_CHANGED,
                current.getDisplayName() + " deleted column " + deleted.name());
    }

    @Transactional
    public List<ColumnResponse> reorderColumns(UUID boardId, ReorderColumnsRequest request) {
        User current = currentUser();
        Board board = findAccessibleBoard(boardId, current);
        requireWrite(board, current);
        List<BoardColumn> columns = columnRepository.findByBoardIdOrderByPositionAsc(boardId);
        if (request.columnIds().size() != columns.size()) {
            throw new IllegalArgumentException("All board columns must be included in the reorder");
        }
        if (new HashSet<>(request.columnIds()).size() != columns.size()) {
            throw new IllegalArgumentException("Column IDs must be unique");
        }
        for (int position = 0; position < request.columnIds().size(); position++) {
            UUID columnId = request.columnIds().get(position);
            BoardColumn column = columns.stream()
                    .filter(item -> item.getId().equals(columnId))
                    .findFirst()
                    .orElseThrow(() -> new ResourceNotFoundException("Column not found"));
            column.setPosition(position);
        }
        List<ColumnResponse> response = columnRepository.findByBoardIdOrderByPositionAsc(boardId).stream()
                .map(this::toColumnResponse)
                .toList();
        UUID[] columnIds = response.stream().map(ColumnResponse::id).toArray(UUID[]::new);
        eventPublisher.publish(boardId, BoardEvent.BoardEventType.COLUMNS_REORDERED,
                null, null, columnIds);
        return response;
    }

    @Transactional
    public CardResponse createCard(UUID boardId, UUID columnId, CardRequest request) {
        User current = currentUser();
        Board board = findAccessibleBoard(boardId, current);
        requireWrite(board, current);
        BoardColumn column = findColumn(boardId, columnId);
        List<Card> cards = cardRepository.findByColumnIdOrderByPositionAsc(columnId);
        Card card = new Card();
        card.setColumn(column);
        card.setTitle(request.title().trim());
        card.setDescription(normalizeDescription(request.description()));
        card.setPriority(request.priority() == null ? CardPriority.MEDIUM : request.priority());
        card.setPosition(cards.size());
        CardResponse response = toCardResponse(cardRepository.save(card));
        eventPublisher.publish(boardId, BoardEvent.BoardEventType.CARD_CREATED, null, response, null);
        recordActivity(board, current, ActivityType.CARD_CHANGED,
                current.getDisplayName() + " created card " + card.getTitle());
        return response;
    }

    @Transactional
    public CardResponse updateCard(UUID boardId, UUID columnId, UUID cardId, CardRequest request) {
        User current = currentUser();
        Board board = findAccessibleBoard(boardId, current);
        requireWrite(board, current);
        Card card = findCard(boardId, columnId, cardId);
        card.setTitle(request.title().trim());
        card.setDescription(normalizeDescription(request.description()));
        if (request.priority() != null) card.setPriority(request.priority());
        CardResponse response = toCardResponse(cardRepository.save(card));
        eventPublisher.publish(boardId, BoardEvent.BoardEventType.CARD_UPDATED, null, response, null);
        recordActivity(board, current, ActivityType.CARD_CHANGED,
                current.getDisplayName() + " updated card " + card.getTitle());
        return response;
    }

    @Transactional
    public void deleteCard(UUID boardId, UUID columnId, UUID cardId) {
        User current = currentUser();
        Board board = findAccessibleBoard(boardId, current);
        requireWrite(board, current);
        Card card = findCard(boardId, columnId, cardId);
        BoardColumn source = card.getColumn();
        CardResponse deleted = toCardResponse(card);
        cardRepository.delete(card);
        normalizeCards(source.getId());
        eventPublisher.publish(boardId, BoardEvent.BoardEventType.CARD_DELETED, null, deleted, null);
        recordActivity(board, current, ActivityType.CARD_CHANGED,
                current.getDisplayName() + " deleted card " + deleted.title());
    }

    @Transactional
    public CardResponse moveCard(UUID boardId, UUID columnId, UUID cardId, MoveCardRequest request) {
        User current = currentUser();
        Board board = findAccessibleBoard(boardId, current);
        requireWrite(board, current);
        Card card = findCard(boardId, columnId, cardId);
        BoardColumn source = card.getColumn();
        BoardColumn target = findColumn(boardId, request.targetColumnId());

        if (source.getId().equals(target.getId())) {
            List<Card> cards = new ArrayList<>(cardRepository.findByColumnIdOrderByPositionAsc(source.getId()));
            cards.removeIf(item -> item.getId().equals(cardId));
            int targetPosition = Math.min(Math.max(request.targetPosition(), 0), cards.size());
            cards.add(targetPosition, card);
            for (int position = 0; position < cards.size(); position++) {
                cards.get(position).setPosition(position);
            }
        } else {
            List<Card> sourceCards = cardRepository.findByColumnIdOrderByPositionAsc(source.getId());
            sourceCards.removeIf(item -> item.getId().equals(cardId));
            for (int position = 0; position < sourceCards.size(); position++) {
                sourceCards.get(position).setPosition(position);
            }

            List<Card> targetCards = new ArrayList<>(cardRepository.findByColumnIdOrderByPositionAsc(target.getId()));
            int targetPosition = Math.min(Math.max(request.targetPosition(), 0), targetCards.size());
            targetCards.add(targetPosition, card);
            card.setColumn(target);
            for (int position = 0; position < targetCards.size(); position++) {
                targetCards.get(position).setPosition(position);
            }
        }
        CardResponse response = toCardResponse(cardRepository.save(card));
        eventPublisher.publish(boardId, BoardEvent.BoardEventType.CARD_MOVED, null, response, null);
        recordActivity(board, current, ActivityType.CARD_CHANGED,
                current.getDisplayName() + " moved card " + card.getTitle());
        return response;
    }

    @Transactional(readOnly = true)
    public List<BoardEventResponse> getMissedEvents(UUID boardId, long afterSequence) {
        User current = currentUser();
        findAccessibleBoard(boardId, current);
        return eventRepository
                .findTop100ByBoardIdAndSequenceNumberGreaterThanOrderBySequenceNumberAsc(
                        boardId, afterSequence)
                .stream()
                .map(this::toEventResponse)
                .toList();
    }

    private BoardEventResponse toEventResponse(BoardEventRecord record) {
        return new BoardEventResponse(
                record.getEventId(),
                record.getBoardId(),
                record.getSequenceNumber(),
                record.getEventType(),
                record.getOccurredAt(),
                record.getPayload());
    }

    private Board findAccessibleBoard(UUID boardId, User current) {
        Board board = boardRepository.findById(boardId)
                .orElseThrow(() -> new ResourceNotFoundException("Board not found"));
        BoardRole role = roleFor(board, current);
        if (board.getVisibility() != BoardVisibility.PUBLIC
                && !board.getOwner().getId().equals(current.getId())
                && role == null) {
            throw new ForbiddenException("You do not have access to this board");
        }
        return board;
    }

    private BoardColumn findColumn(UUID boardId, UUID columnId) {
        BoardColumn column = columnRepository.findById(columnId)
                .orElseThrow(() -> new ResourceNotFoundException("Column not found"));
        if (!column.getBoard().getId().equals(boardId)) {
            throw new ForbiddenException("Column does not belong to this board");
        }
        return column;
    }

    private Card findCard(UUID boardId, UUID columnId, UUID cardId) {
        Card card = cardRepository.findById(cardId)
                .orElseThrow(() -> new ResourceNotFoundException("Card not found"));
        if (!card.getColumn().getId().equals(columnId)
                || !card.getColumn().getBoard().getId().equals(boardId)) {
            throw new ForbiddenException("Card does not belong to this board column");
        }
        return card;
    }

    private void requireWrite(Board board, User current) {
        BoardRole role = roleFor(board, current);
        if (role != BoardRole.OWNER && role != BoardRole.EDITOR) {
            throw new ForbiddenException("Only owners and editors may modify the board");
        }
    }

    private BoardRole roleFor(Board board, User current) {
        if (board.getOwner().getId().equals(current.getId())) return BoardRole.OWNER;
        return boardMemberRepository.findByBoardIdAndUserId(board.getId(), current.getId())
                .map(BoardMember::getRole)
                .orElse(null);
    }

    private void normalizeColumns(UUID boardId) {
        List<BoardColumn> columns = columnRepository.findByBoardIdOrderByPositionAsc(boardId);
        for (int position = 0; position < columns.size(); position++) {
            columns.get(position).setPosition(position);
        }
    }

    private void recordActivity(Board board, User actor, ActivityType type, String description) {
        ActivityLog log = new ActivityLog();
        log.setBoard(board);
        log.setActor(actor);
        log.setType(type);
        log.setDescription(description);
        activityRepository.save(log);
    }

    private void normalizeCards(UUID columnId) {
        List<Card> cards = cardRepository.findByColumnIdOrderByPositionAsc(columnId);
        for (int position = 0; position < cards.size(); position++) {
            cards.get(position).setPosition(position);
        }
    }

    private User currentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof UserDetails principal)) {
            throw new ForbiddenException("Not authenticated");
        }
        return userRepository.findById(UUID.fromString(principal.getUsername()))
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    private com.backend.SyncBoard.board.dto.BoardResponse toBoardResponse(Board board, BoardRole role) {
        return new com.backend.SyncBoard.board.dto.BoardResponse(
                board.getId(), board.getName(), board.getDescription(), board.getVisibility(),
                board.getOwner().getId(), board.getOwner().getDisplayName(), role,
                board.getCreatedAt(), board.getUpdatedAt());
    }

    private ColumnResponse toColumnResponse(BoardColumn column) {
        return new ColumnResponse(column.getId(), column.getName(), column.getPosition());
    }

    private CardResponse toCardResponse(Card card) {
        return new CardResponse(
                card.getId(), card.getColumn().getId(), card.getTitle(),
                card.getDescription(), card.getPriority(), card.getPosition());
    }

    private String normalizeDescription(String description) {
        if (description == null || description.isBlank()) return null;
        return description.trim();
    }
}
