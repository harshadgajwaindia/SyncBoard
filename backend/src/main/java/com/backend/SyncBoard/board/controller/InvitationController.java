package com.backend.SyncBoard.board.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.backend.SyncBoard.board.dto.BoardMemberResponse;
import com.backend.SyncBoard.board.service.TeamCollaborationService;

@RestController
@RequestMapping("/api/invitations")
public class InvitationController {
    private final TeamCollaborationService teamService;

    public InvitationController(TeamCollaborationService teamService) {
        this.teamService = teamService;
    }

    @PostMapping("/{token}/accept")
    public BoardMemberResponse accept(@PathVariable String token) {
        return teamService.acceptInvitation(token);
    }
}
