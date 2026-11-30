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

import com.backend.SyncBoard.board.dto.AddBoardMemberRequest;
import com.backend.SyncBoard.board.dto.BoardMemberResponse;
import com.backend.SyncBoard.board.dto.BoardResponse;
import com.backend.SyncBoard.board.dto.CreateBoardRequest;
import com.backend.SyncBoard.board.dto.UpdateBoardRequest;
import com.backend.SyncBoard.board.service.BoardService;
import com.backend.SyncBoard.board.service.TeamCollaborationService;
import com.backend.SyncBoard.board.dto.CreateInvitationRequest;
import com.backend.SyncBoard.board.dto.BoardInvitationResponse;
import com.backend.SyncBoard.board.dto.UpdateMemberRoleRequest;
import com.backend.SyncBoard.board.dto.ActivityLogResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/boards")
public class BoardController {
    private final BoardService boardService;
    private final TeamCollaborationService teamService;

    public BoardController(BoardService boardService, TeamCollaborationService teamService) {
        this.boardService = boardService;
        this.teamService = teamService;
    }

    @GetMapping
    public List<BoardResponse> list() {
        return boardService.listBoards();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BoardResponse create(@Valid @RequestBody CreateBoardRequest request) {
        return boardService.create(request);
    }

    @GetMapping("/{boardId}")
    public BoardResponse get(@PathVariable UUID boardId) {
        return boardService.get(boardId);
    }

    @PutMapping("/{boardId}")
    public BoardResponse update(@PathVariable UUID boardId, @Valid @RequestBody UpdateBoardRequest request) {
        return boardService.update(boardId, request);
    }

    @DeleteMapping("/{boardId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID boardId) {
        boardService.delete(boardId);
    }

    @GetMapping("/{boardId}/members")
    public List<BoardMemberResponse> listMembers(@PathVariable UUID boardId) {
        return boardService.listMembers(boardId);
    }

    @PostMapping("/{boardId}/members")
    @ResponseStatus(HttpStatus.CREATED)
    public BoardMemberResponse addMember(@PathVariable UUID boardId,
                                         @Valid @RequestBody AddBoardMemberRequest request) {
        return boardService.addMember(boardId, request);
    }

    @DeleteMapping("/{boardId}/members/{memberId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeMember(@PathVariable UUID boardId, @PathVariable UUID memberId) {
        boardService.removeMember(boardId, memberId);
    }

    @PostMapping("/{boardId}/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    public BoardInvitationResponse createInvitation(@PathVariable UUID boardId,
                                                     @Valid @RequestBody CreateInvitationRequest request) {
        return teamService.createInvitation(boardId, request.role());
    }

    @GetMapping("/{boardId}/invitations")
    public List<BoardInvitationResponse> listInvitations(@PathVariable UUID boardId) {
        return teamService.listInvitations(boardId);
    }

    @DeleteMapping("/{boardId}/invitations/{invitationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeInvitation(@PathVariable UUID boardId, @PathVariable UUID invitationId) {
        teamService.revokeInvitation(boardId, invitationId);
    }

    @PutMapping("/{boardId}/members/{memberId}/role")
    public BoardMemberResponse updateMemberRole(@PathVariable UUID boardId,
                                                @PathVariable UUID memberId,
                                                @Valid @RequestBody UpdateMemberRoleRequest request) {
        return teamService.updateMemberRole(boardId, memberId, request);
    }

    @DeleteMapping("/{boardId}/members/{memberId}/team")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeTeamMember(@PathVariable UUID boardId, @PathVariable UUID memberId) {
        teamService.removeMember(boardId, memberId);
    }

    @GetMapping("/{boardId}/activity")
    public Page<ActivityLogResponse> activity(@PathVariable UUID boardId,
                                               @PageableDefault(size = 20) Pageable pageable) {
        return teamService.getActivity(boardId, pageable);
    }
}
