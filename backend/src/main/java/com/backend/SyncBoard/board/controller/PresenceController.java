package com.backend.SyncBoard.board.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.backend.SyncBoard.board.dto.PresenceResponse;
import com.backend.SyncBoard.config.RedisBoardEventBus;
import com.backend.SyncBoard.common.exception.ForbiddenException;
import com.backend.SyncBoard.common.exception.ResourceNotFoundException;
import com.backend.SyncBoard.user.entity.User;
import com.backend.SyncBoard.user.repository.UserRepository;
import com.backend.SyncBoard.board.entity.Board;
import com.backend.SyncBoard.board.entity.BoardVisibility;
import com.backend.SyncBoard.board.repository.BoardRepository;
import com.backend.SyncBoard.board.repository.BoardMemberRepository;

@RestController
@RequestMapping("/api/boards/{boardId}/presence")
public class PresenceController {
    private final RedisBoardEventBus eventBus;
    private final UserRepository userRepository;
    private final BoardRepository boardRepository;
    private final BoardMemberRepository boardMemberRepository;

    public PresenceController(RedisBoardEventBus eventBus,
                              UserRepository userRepository,
                              BoardRepository boardRepository,
                              BoardMemberRepository boardMemberRepository) {
        this.eventBus = eventBus;
        this.userRepository = userRepository;
        this.boardRepository = boardRepository;
        this.boardMemberRepository = boardMemberRepository;
    }

    @PostMapping("/heartbeat")
    public void heartbeat(@PathVariable UUID boardId,
                          @RequestParam String sessionId) {
        User current = currentUser();
        requireBoardAccess(boardId, current);
        eventBus.heartbeat(boardId, current.getId(), sessionId, current.getDisplayName());
    }

    @DeleteMapping("/session")
    public void removeSession(@PathVariable UUID boardId,
                              @RequestParam String sessionId) {
        User current = currentUser();
        requireBoardAccess(boardId, current);
        eventBus.removePresence(boardId, current.getId(), sessionId);
    }

    @GetMapping
    public List<PresenceResponse> presence(@PathVariable UUID boardId) {
        requireBoardAccess(boardId, currentUser());
        return eventBus.listPresence(boardId).stream()
                .map(entry -> new PresenceResponse(
                        entry.userId(), entry.displayName(), entry.sessionCount()))
                .toList();
    }

    private void requireBoardAccess(UUID boardId, User current) {
        Board board = boardRepository.findById(boardId)
                .orElseThrow(() -> new ResourceNotFoundException("Board not found"));
        boolean member = board.getOwner().getId().equals(current.getId())
                || boardMemberRepository.findByBoardIdAndUserId(boardId, current.getId()).isPresent();
        if (board.getVisibility() != BoardVisibility.PUBLIC && !member) {
            throw new ForbiddenException("You do not have access to this board");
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
}
