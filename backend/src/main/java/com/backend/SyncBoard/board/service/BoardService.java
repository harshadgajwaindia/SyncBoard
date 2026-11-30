package com.backend.SyncBoard.board.service;

import java.util.List;
import java.util.UUID;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.backend.SyncBoard.board.dto.AddBoardMemberRequest;
import com.backend.SyncBoard.board.dto.BoardMemberResponse;
import com.backend.SyncBoard.board.dto.BoardResponse;
import com.backend.SyncBoard.board.dto.CreateBoardRequest;
import com.backend.SyncBoard.board.dto.UpdateBoardRequest;
import com.backend.SyncBoard.board.entity.Board;
import com.backend.SyncBoard.board.entity.BoardMember;
import com.backend.SyncBoard.board.entity.BoardRole;
import com.backend.SyncBoard.board.entity.BoardVisibility;
import com.backend.SyncBoard.board.repository.BoardMemberRepository;
import com.backend.SyncBoard.board.repository.BoardRepository;
import com.backend.SyncBoard.common.exception.ConflictException;
import com.backend.SyncBoard.common.exception.ForbiddenException;
import com.backend.SyncBoard.common.exception.ResourceNotFoundException;
import com.backend.SyncBoard.user.entity.User;
import com.backend.SyncBoard.user.repository.UserRepository;

@Service
public class BoardService {
    private final BoardRepository boardRepository;
    private final BoardMemberRepository boardMemberRepository;
    private final UserRepository userRepository;
    private final int maxMembers;

    public BoardService(BoardRepository boardRepository,
                        BoardMemberRepository boardMemberRepository,
                        UserRepository userRepository,
                        @Value("${syncboard.board.max-members:50}") int maxMembers) {
        this.boardRepository = boardRepository;
        this.boardMemberRepository = boardMemberRepository;
        this.userRepository = userRepository;
        this.maxMembers = maxMembers;
    }

    @Transactional(readOnly = true)
    public List<BoardResponse> listBoards() {
        User current = currentUser();
        return boardRepository.findAccessibleBoards(current.getId()).stream()
                .map(board -> toResponse(board, roleFor(board, current)))
                .toList();
    }

    @Transactional
    public BoardResponse create(CreateBoardRequest request) {
        User owner = currentUser();
        Board board = new Board();
        board.setName(request.name().trim());
        board.setDescription(normalizeDescription(request.description()));
        board.setVisibility(request.visibility() == null ? BoardVisibility.PRIVATE : request.visibility());
        board.setOwner(owner);
        Board saved = boardRepository.save(board);
        return toResponse(saved, BoardRole.OWNER);
    }

    @Transactional(readOnly = true)
    public BoardResponse get(UUID boardId) {
        User current = currentUser();
        Board board = findBoard(boardId);
        BoardRole role = roleFor(board, current);
        if (board.getVisibility() != BoardVisibility.PUBLIC
                && !board.getOwner().getId().equals(current.getId())
                && role == null) {
            throw new ForbiddenException("You do not have access to this board");
        }
        return toResponse(board, role);
    }

    @Transactional
    public BoardResponse update(UUID boardId, UpdateBoardRequest request) {
        User current = currentUser();
        Board board = findBoard(boardId);
        BoardRole role = roleFor(board, current);
        if (role != BoardRole.OWNER && role != BoardRole.EDITOR) {
            throw new ForbiddenException("Only owners and editors may update this board");
        }
        board.setName(request.name().trim());
        board.setDescription(normalizeDescription(request.description()));
        if (request.visibility() != null) board.setVisibility(request.visibility());
        return toResponse(boardRepository.save(board), role);
    }

    @Transactional
    public void delete(UUID boardId) {
        User current = currentUser();
        Board board = findBoard(boardId);
        if (!board.getOwner().getId().equals(current.getId())) {
            throw new ForbiddenException("Only the board owner may delete this board");
        }
        boardRepository.delete(board);
    }

    @Transactional
    public BoardMemberResponse addMember(UUID boardId, AddBoardMemberRequest request) {
        User current = currentUser();
        Board board = findBoard(boardId);
        requireOwner(board, current);
        if (request.role() == BoardRole.OWNER) {
            throw new ForbiddenException("OWNER is assigned only to the board owner");
        }
        User member = userRepository.findByEmailIgnoreCase(request.email().trim())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if (board.getOwner().getId().equals(member.getId())) {
            throw new ConflictException("The board owner is already a member");
        }
        if (boardMemberRepository.findByBoardIdAndUserId(boardId, member.getId()).isPresent()) {
            throw new ConflictException("User is already a board member");
        }
        if (boardMemberRepository.findByBoardId(boardId).size() >= maxMembers) {
            throw new ConflictException("Board membership limit reached");
        }
        BoardMember boardMember = new BoardMember();
        boardMember.setBoard(board);
        boardMember.setUser(member);
        boardMember.setRole(request.role());
        boardMember = boardMemberRepository.save(boardMember);
        return toMemberResponse(boardMember);
    }

    @Transactional(readOnly = true)
    public List<BoardMemberResponse> listMembers(UUID boardId) {
        User current = currentUser();
        Board board = findBoard(boardId);
        BoardRole role = roleFor(board, current);
        if (role == null && board.getVisibility() != BoardVisibility.PUBLIC) {
            throw new ForbiddenException("You do not have access to this board");
        }
        return boardMemberRepository.findByBoardId(boardId).stream()
                .map(this::toMemberResponse)
                .toList();
    }

    @Transactional
    public void removeMember(UUID boardId, UUID memberId) {
        User current = currentUser();
        Board board = findBoard(boardId);
        requireOwner(board, current);
        BoardMember member = boardMemberRepository.findById(memberId)
                .orElseThrow(() -> new ResourceNotFoundException("Board member not found"));
        if (!member.getBoard().getId().equals(boardId)) {
            throw new ForbiddenException("Board member does not belong to this board");
        }
        boardMemberRepository.delete(member);
    }

    private Board findBoard(UUID boardId) {
        return boardRepository.findById(boardId)
                .orElseThrow(() -> new ResourceNotFoundException("Board not found"));
    }

    private void requireOwner(Board board, User current) {
        if (!board.getOwner().getId().equals(current.getId())) {
            throw new ForbiddenException("Only the board owner may manage members");
        }
    }

    private BoardRole roleFor(Board board, User current) {
        if (board.getOwner().getId().equals(current.getId())) return BoardRole.OWNER;
        return boardMemberRepository.findByBoardIdAndUserId(board.getId(), current.getId())
                .map(BoardMember::getRole)
                .orElse(null);
    }

    private BoardResponse toResponse(Board board, BoardRole role) {
        return new BoardResponse(
                board.getId(),
                board.getName(),
                board.getDescription(),
                board.getVisibility(),
                board.getOwner().getId(),
                board.getOwner().getDisplayName(),
                role,
                board.getCreatedAt(),
                board.getUpdatedAt());
    }

    private BoardMemberResponse toMemberResponse(BoardMember member) {
        return new BoardMemberResponse(
                member.getId(),
                member.getUser().getId(),
                member.getUser().getEmail(),
                member.getUser().getDisplayName(),
                member.getRole());
    }

    private User currentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof UserDetails principal)) {
            throw new ForbiddenException("Not authenticated");
        }
        return userRepository.findById(UUID.fromString(principal.getUsername()))
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    private String normalizeDescription(String description) {
        if (description == null || description.isBlank()) return null;
        return description.trim();
    }
}
