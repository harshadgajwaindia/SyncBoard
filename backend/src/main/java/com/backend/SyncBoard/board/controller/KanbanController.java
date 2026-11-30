package com.backend.SyncBoard.board.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.backend.SyncBoard.board.dto.CardRequest;
import com.backend.SyncBoard.board.dto.CardResponse;
import com.backend.SyncBoard.board.dto.ColumnRequest;
import com.backend.SyncBoard.board.dto.ColumnResponse;
import com.backend.SyncBoard.board.dto.KanbanBoardResponse;
import com.backend.SyncBoard.board.dto.BoardEventResponse;
import com.backend.SyncBoard.board.dto.MoveCardRequest;
import com.backend.SyncBoard.board.dto.ReorderColumnsRequest;
import com.backend.SyncBoard.board.service.KanbanService;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.RequestParam;

@RestController
@RequestMapping("/api/boards/{boardId}")
public class KanbanController {
    private final KanbanService kanbanService;

    public KanbanController(KanbanService kanbanService) {
        this.kanbanService = kanbanService;
    }

    @GetMapping("/kanban")
    public KanbanBoardResponse getBoard(@PathVariable UUID boardId) {
        return kanbanService.getBoard(boardId);
    }

    @GetMapping("/events")
    public List<BoardEventResponse> getMissedEvents(@PathVariable UUID boardId,
                                                     @RequestParam(defaultValue = "0") long afterSequence) {
        return kanbanService.getMissedEvents(boardId, afterSequence);
    }

    @PostMapping("/columns")
    @ResponseStatus(HttpStatus.CREATED)
    public ColumnResponse createColumn(@PathVariable UUID boardId, @Valid @RequestBody ColumnRequest request) {
        return kanbanService.createColumn(boardId, request);
    }

    @PutMapping("/columns/{columnId}")
    public ColumnResponse updateColumn(@PathVariable UUID boardId, @PathVariable UUID columnId,
                                       @Valid @RequestBody ColumnRequest request) {
        return kanbanService.updateColumn(boardId, columnId, request);
    }

    @PutMapping("/columns/order")
    public List<ColumnResponse> reorderColumns(@PathVariable UUID boardId,
                                               @Valid @RequestBody ReorderColumnsRequest request) {
        return kanbanService.reorderColumns(boardId, request);
    }

    @DeleteMapping("/columns/{columnId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteColumn(@PathVariable UUID boardId, @PathVariable UUID columnId) {
        kanbanService.deleteColumn(boardId, columnId);
    }

    @PostMapping("/columns/{columnId}/cards")
    @ResponseStatus(HttpStatus.CREATED)
    public CardResponse createCard(@PathVariable UUID boardId, @PathVariable UUID columnId,
                                   @Valid @RequestBody CardRequest request) {
        return kanbanService.createCard(boardId, columnId, request);
    }

    @PutMapping("/columns/{columnId}/cards/{cardId}")
    public CardResponse updateCard(@PathVariable UUID boardId, @PathVariable UUID columnId,
                                   @PathVariable UUID cardId, @Valid @RequestBody CardRequest request) {
        return kanbanService.updateCard(boardId, columnId, cardId, request);
    }

    @PutMapping("/columns/{columnId}/cards/{cardId}/move")
    public CardResponse moveCard(@PathVariable UUID boardId, @PathVariable UUID columnId,
                                 @PathVariable UUID cardId, @Valid @RequestBody MoveCardRequest request) {
        return kanbanService.moveCard(boardId, columnId, cardId, request);
    }

    @DeleteMapping("/columns/{columnId}/cards/{cardId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteCard(@PathVariable UUID boardId, @PathVariable UUID columnId,
                           @PathVariable UUID cardId) {
        kanbanService.deleteCard(boardId, columnId, cardId);
    }
}
