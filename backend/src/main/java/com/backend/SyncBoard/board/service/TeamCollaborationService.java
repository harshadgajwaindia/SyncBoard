package com.backend.SyncBoard.board.service;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.backend.SyncBoard.board.dto.ActivityLogResponse;
import com.backend.SyncBoard.board.dto.BoardInvitationResponse;
import com.backend.SyncBoard.board.dto.BoardEvent;
import com.backend.SyncBoard.board.dto.UpdateMemberRoleRequest;
import com.backend.SyncBoard.board.dto.BoardMemberResponse;
import com.backend.SyncBoard.board.entity.ActivityLog;
import com.backend.SyncBoard.board.entity.ActivityType;
import com.backend.SyncBoard.board.entity.Board;
import com.backend.SyncBoard.board.entity.BoardInvitation;
import com.backend.SyncBoard.board.entity.BoardMember;
import com.backend.SyncBoard.board.entity.BoardRole;
import com.backend.SyncBoard.board.repository.ActivityLogRepository;
import com.backend.SyncBoard.board.repository.BoardInvitationRepository;
import com.backend.SyncBoard.board.repository.BoardMemberRepository;
import com.backend.SyncBoard.board.repository.BoardRepository;
import com.backend.SyncBoard.common.exception.ConflictException;
import com.backend.SyncBoard.common.exception.ForbiddenException;
import com.backend.SyncBoard.common.exception.ResourceNotFoundException;
import com.backend.SyncBoard.user.entity.User;
import com.backend.SyncBoard.user.repository.UserRepository;

@Service
public class TeamCollaborationService {
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final BoardRepository boardRepository;
    private final BoardMemberRepository boardMemberRepository;
    private final BoardInvitationRepository invitationRepository;
    private final ActivityLogRepository activityRepository;
    private final UserRepository userRepository;
    private final BoardEventPublisher eventPublisher;
    private final int maxMembers;
    private final int invitationExpirationHours;

    public TeamCollaborationService(BoardRepository boardRepository,
                                    BoardMemberRepository boardMemberRepository,
                                    BoardInvitationRepository invitationRepository,
                                    ActivityLogRepository activityRepository,
                                    UserRepository userRepository,
                                    BoardEventPublisher eventPublisher,
                                    @Value("${syncboard.board.max-members:50}") int maxMembers,
                                    @Value("${syncboard.invitation.expiration-hours:168}") int invitationExpirationHours) {
        this.boardRepository = boardRepository;
        this.boardMemberRepository = boardMemberRepository;
        this.invitationRepository = invitationRepository;
        this.activityRepository = activityRepository;
        this.userRepository = userRepository;
        this.eventPublisher = eventPublisher;
        this.maxMembers = maxMembers;
        this.invitationExpirationHours = invitationExpirationHours;
    }

    @Transactional
    public BoardInvitationResponse createInvitation(UUID boardId, BoardRole role) {
        User actor = currentUser();
        Board board = findBoard(boardId);
        requireOwner(board, actor);
        if (role == BoardRole.OWNER) {
            throw new ForbiddenException("Invitations cannot assign the OWNER role");
        }
        if (boardMemberRepository.findByBoardId(boardId).size() >= maxMembers) {
            throw new ConflictException("Board membership limit reached");
        }

        BoardInvitation invitation = new BoardInvitation();
        invitation.setBoard(board);
        invitation.setInvitedBy(actor);
        invitation.setToken(generateToken());
        invitation.setRole(role);
        invitation.setExpiresAt(Instant.now().plusSeconds(invitationExpirationHours * 3600L));
        invitation = invitationRepository.save(invitation);
        recordActivity(board, actor, ActivityType.INVITATION_CREATED,
                "Created a " + role.name() + " invitation");
        return toInvitationResponse(invitation);
    }

    @Transactional(readOnly = true)
    public List<BoardInvitationResponse> listInvitations(UUID boardId) {
        User actor = currentUser();
        Board board = findBoard(boardId);
        requireOwner(board, actor);
        return invitationRepository.findByBoardIdOrderByCreatedAtDesc(boardId).stream()
                .map(this::toInvitationResponse)
                .toList();
    }

    @Transactional
    public void revokeInvitation(UUID boardId, UUID invitationId) {
        User actor = currentUser();
        Board board = findBoard(boardId);
        requireOwner(board, actor);
        BoardInvitation invitation = invitationRepository.findById(invitationId)
                .orElseThrow(() -> new ResourceNotFoundException("Invitation not found"));
        if (!invitation.getBoard().getId().equals(boardId)) {
            throw new ForbiddenException("Invitation does not belong to this board");
        }
        if (invitation.getRevokedAt() == null) {
            invitation.setRevokedAt(Instant.now());
            recordActivity(board, actor, ActivityType.INVITATION_REVOKED,
                    "Revoked a board invitation");
        }
    }

    @Transactional
    public BoardMemberResponse acceptInvitation(String token) {
        User user = currentUser();
        BoardInvitation invitation = invitationRepository.findByToken(token)
                .orElseThrow(() -> new ResourceNotFoundException("Invitation not found"));
        Instant now = Instant.now();
        if (invitation.getRevokedAt() != null) {
            throw new ConflictException("Invitation has been revoked");
        }
        if (invitation.getAcceptedAt() != null) {
            throw new ConflictException("Invitation has already been accepted");
        }
        if (invitation.getExpiresAt().isBefore(now) || invitation.getExpiresAt().equals(now)) {
            throw new ConflictException("Invitation has expired");
        }
        Board board = invitation.getBoard();
        if (boardMemberRepository.findByBoardIdAndUserId(board.getId(), user.getId()).isPresent()) {
            throw new ConflictException("You are already a board member");
        }
        if (boardMemberRepository.findByBoardId(board.getId()).size() >= maxMembers) {
            throw new ConflictException("Board membership limit reached");
        }

        BoardMember member = new BoardMember();
        member.setBoard(board);
        member.setUser(user);
        member.setRole(invitation.getRole());
        member = boardMemberRepository.save(member);
        invitation.setAcceptedAt(now);
        recordActivity(board, user, ActivityType.INVITATION_ACCEPTED,
                user.getDisplayName() + " joined the board");
        return toMemberResponse(member);
    }

    @Transactional
    public BoardMemberResponse updateMemberRole(UUID boardId, UUID memberId,
                                                UpdateMemberRoleRequest request) {
        User actor = currentUser();
        Board board = findBoard(boardId);
        requireOwner(board, actor);
        if (request.role() == BoardRole.OWNER) {
            throw new ForbiddenException("OWNER role cannot be assigned through member management");
        }
        BoardMember member = boardMemberRepository.findById(memberId)
                .orElseThrow(() -> new ResourceNotFoundException("Board member not found"));
        if (!member.getBoard().getId().equals(boardId)) {
            throw new ForbiddenException("Member does not belong to this board");
        }
        member.setRole(request.role());
        member = boardMemberRepository.saveAndFlush(member);
        recordActivity(board, actor, ActivityType.MEMBER_ROLE_CHANGED,
                "Changed " + member.getUser().getDisplayName() + " role to " + request.role());
        eventPublisher.publish(boardId, BoardEvent.BoardEventType.MEMBER_ROLE_CHANGED,
                null, null, null);
        return toMemberResponse(member);
    }

    @Transactional
    public void removeMember(UUID boardId, UUID memberId) {
        User actor = currentUser();
        Board board = findBoard(boardId);
        requireOwner(board, actor);
        BoardMember member = boardMemberRepository.findById(memberId)
                .orElseThrow(() -> new ResourceNotFoundException("Board member not found"));
        if (!member.getBoard().getId().equals(boardId)) {
            throw new ForbiddenException("Member does not belong to this board");
        }
        String name = member.getUser().getDisplayName();
        boardMemberRepository.delete(member);
        recordActivity(board, actor, ActivityType.MEMBER_REMOVED,
                "Removed " + name + " from the board");
    }

    @Transactional(readOnly = true)
    public Page<ActivityLogResponse> getActivity(UUID boardId, Pageable pageable) {
        User actor = currentUser();
        Board board = findBoard(boardId);
        if (board.getVisibility() == com.backend.SyncBoard.board.entity.BoardVisibility.PUBLIC
                || board.getOwner().getId().equals(actor.getId())
                || boardMemberRepository.findByBoardIdAndUserId(boardId, actor.getId()).isPresent()) {
            return activityRepository.findByBoardIdOrderByCreatedAtDesc(boardId, pageable)
                    .map(this::toActivityResponse);
        }
        throw new ForbiddenException("You do not have access to this board");
    }

    private void recordActivity(Board board, User actor, ActivityType type, String description) {
        ActivityLog log = new ActivityLog();
        log.setBoard(board);
        log.setActor(actor);
        log.setType(type);
        log.setDescription(description);
        activityRepository.save(log);
    }

    private String generateToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private Board findBoard(UUID boardId) {
        return boardRepository.findById(boardId)
                .orElseThrow(() -> new ResourceNotFoundException("Board not found"));
    }

    private void requireOwner(Board board, User actor) {
        if (!board.getOwner().getId().equals(actor.getId())) {
            throw new ForbiddenException("Only the board owner may perform this action");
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

    private BoardMemberResponse toMemberResponse(BoardMember member) {
        return new BoardMemberResponse(
                member.getId(), member.getUser().getId(), member.getUser().getEmail(),
                member.getUser().getDisplayName(), member.getRole());
    }

    private BoardInvitationResponse toInvitationResponse(BoardInvitation invitation) {
        return new BoardInvitationResponse(
                invitation.getId(), invitation.getBoard().getId(), invitation.getToken(),
                invitation.getRole(), invitation.getExpiresAt(), invitation.getAcceptedAt(),
                invitation.getRevokedAt(), invitation.getCreatedAt());
    }

    private ActivityLogResponse toActivityResponse(ActivityLog log) {
        return new ActivityLogResponse(
                log.getId(),
                log.getActor() == null ? null : log.getActor().getId(),
                log.getActor() == null ? null : log.getActor().getDisplayName(),
                log.getType(),
                log.getDescription(),
                log.getCreatedAt());
    }
}
