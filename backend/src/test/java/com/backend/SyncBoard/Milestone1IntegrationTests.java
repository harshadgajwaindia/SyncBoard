package com.backend.SyncBoard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Collections;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.PageRequest;
import jakarta.persistence.EntityManager;
import jakarta.persistence.OptimisticLockException;

import com.backend.SyncBoard.auth.dto.AuthResponse;
import com.backend.SyncBoard.board.dto.CreateBoardRequest;
import com.backend.SyncBoard.board.dto.UpdateBoardRequest;
import com.backend.SyncBoard.board.dto.AddBoardMemberRequest;
import com.backend.SyncBoard.board.dto.ColumnRequest;
import com.backend.SyncBoard.board.dto.CardRequest;
import com.backend.SyncBoard.board.dto.MoveCardRequest;
import com.backend.SyncBoard.board.dto.ReorderColumnsRequest;
import com.backend.SyncBoard.board.dto.UpdateMemberRoleRequest;
import com.backend.SyncBoard.board.entity.BoardRole;
import com.backend.SyncBoard.board.entity.CardPriority;
import com.backend.SyncBoard.board.entity.BoardVisibility;
import com.backend.SyncBoard.board.entity.Card;
import com.backend.SyncBoard.board.service.BoardService;
import com.backend.SyncBoard.board.service.KanbanService;
import com.backend.SyncBoard.board.service.TeamCollaborationService;
import com.backend.SyncBoard.board.repository.BoardInvitationRepository;
import com.backend.SyncBoard.common.exception.ConflictException;
import com.backend.SyncBoard.common.exception.ForbiddenException;
import java.time.Instant;
import com.backend.SyncBoard.user.dto.LoginRequest;
import com.backend.SyncBoard.user.dto.RegisterRequest;
import com.backend.SyncBoard.user.service.AuthService;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class Milestone1IntegrationTests {
    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthService authService;

    @Autowired
    private BoardService boardService;

    @Autowired
    private KanbanService kanbanService;

    @Autowired
    private TeamCollaborationService teamService;

    @Autowired
    private BoardInvitationRepository invitationRepository;

    @Autowired
    private EntityManager entityManager;

    @Test
    void registerAndLoginWork() {
        AuthResponse registered = authService.register(
                new RegisterRequest("owner@example.com", "password123", "Owner"));

        assertEquals("owner@example.com", registered.user().email());
        assertEquals("Owner", registered.user().displayName());

        AuthResponse loggedIn = authService.login(
                new LoginRequest("owner@example.com", "password123"));
        assertEquals(registered.user().id(), loggedIn.user().id());

        assertThrows(BadCredentialsException.class,
                () -> authService.login(new LoginRequest("owner@example.com", "wrong-password")));
    }

    @Test
    void privateBoardCannotBeViewedByAnotherUserAndOwnerCanCrud() {
        AuthResponse owner = authService.register(
                new RegisterRequest("board-owner@example.com", "password123", "Board Owner"));
        AuthResponse outsider = authService.register(
                new RegisterRequest("outsider@example.com", "password123", "Outsider"));

        authenticate(owner);
        var created = boardService.create(
                new CreateBoardRequest("Private roadmap", "Internal", BoardVisibility.PRIVATE));

        authenticate(outsider);
        assertThrows(ForbiddenException.class, () -> boardService.get(created.id()));

        authenticate(owner);
        var updated = boardService.update(created.id(),
                new UpdateBoardRequest("Updated roadmap", "Still internal", BoardVisibility.PRIVATE));
        assertEquals("Updated roadmap", updated.name());

        boardService.delete(created.id());
        assertEquals(0, boardService.listBoards().size());
    }

    @Test
    void kanbanCrudOrderingMovementAndViewerPermissionWork() {
        AuthResponse owner = authService.register(
                new RegisterRequest("kanban-owner@example.com", "password123", "Owner"));
        AuthResponse viewer = authService.register(
                new RegisterRequest("kanban-viewer@example.com", "password123", "Viewer"));

        authenticate(owner);
        var board = boardService.create(
                new CreateBoardRequest("Sprint board", "Milestone 2", BoardVisibility.PRIVATE));
        boardService.addMember(board.id(),
                new AddBoardMemberRequest("kanban-viewer@example.com", BoardRole.VIEWER));

        var todo = kanbanService.createColumn(board.id(), new ColumnRequest("Todo"));
        var done = kanbanService.createColumn(board.id(), new ColumnRequest("Done"));
        var card = kanbanService.createCard(board.id(), todo.id(),
                new CardRequest("Design API", "Add DTOs and endpoints", CardPriority.HIGH));

        kanbanService.reorderColumns(board.id(),
                new ReorderColumnsRequest(java.util.List.of(done.id(), todo.id())));

        var moved = kanbanService.moveCard(board.id(), todo.id(), card.id(),
                new MoveCardRequest(done.id(), 0));
        assertEquals(done.id(), moved.columnId());
        assertEquals(0, moved.position());

        authenticate(viewer);
        assertThrows(ForbiddenException.class,
                () -> kanbanService.createColumn(board.id(), new ColumnRequest("Blocked")));
        assertThrows(ForbiddenException.class,
                () -> kanbanService.createCard(board.id(), done.id(),
                        new CardRequest("Blocked card", null, CardPriority.MEDIUM)));

        var kanban = kanbanService.getBoard(board.id());
        assertEquals(2, kanban.columns().size());
        assertEquals(1, kanban.columns().stream()
                .filter(column -> column.id().equals(done.id()))
                .findFirst().orElseThrow().cards().size());
        assertEquals(5, kanban.lastEventSequence());
        assertEquals(5, kanbanService.getMissedEvents(board.id(), 0).size());
    }

    @Test
    void staleCardUpdateIsRejectedByOptimisticLocking() {
        AuthResponse owner = authService.register(
                new RegisterRequest("concurrency-owner@example.com", "password123", "Owner"));
        authenticate(owner);
        var board = boardService.create(
                new CreateBoardRequest("Concurrency board", "Version check", BoardVisibility.PRIVATE));
        var column = kanbanService.createColumn(board.id(), new ColumnRequest("Todo"));
        var response = kanbanService.createCard(board.id(), column.id(),
                new CardRequest("Initial title", null, CardPriority.MEDIUM));
        entityManager.flush();

        Card stale = entityManager.find(Card.class, response.id());
        entityManager.detach(stale);
        Card current = entityManager.find(Card.class, response.id());
        current.setTitle("Updated title");
        entityManager.flush();

        stale.setTitle("Stale title");
        assertThrows(OptimisticLockException.class, () -> entityManager.merge(stale));
    }

    @Test
    void boardMembersCanReadActivityButOutsidersCannot() {
        AuthResponse owner = authService.register(
                new RegisterRequest("activity-owner@example.com", "password123", "Owner"));
        AuthResponse member = authService.register(
                new RegisterRequest("activity-member@example.com", "password123", "Member"));
        AuthResponse outsider = authService.register(
                new RegisterRequest("activity-outsider@example.com", "password123", "Outsider"));

        authenticate(owner);
        var board = boardService.create(
                new CreateBoardRequest("Activity board", null, BoardVisibility.PRIVATE));
        boardService.addMember(board.id(),
                new AddBoardMemberRequest("activity-member@example.com", BoardRole.VIEWER));

        authenticate(member);
        assertEquals(0, teamService.getActivity(board.id(), PageRequest.of(0, 20)).getTotalElements());

        authenticate(outsider);
        assertThrows(ForbiddenException.class,
                () -> teamService.getActivity(board.id(), PageRequest.of(0, 20)));

        authenticate(owner);
        var publicBoard = boardService.create(
                new CreateBoardRequest("Public activity board", null, BoardVisibility.PUBLIC));
        authenticate(outsider);
        assertEquals(0, teamService.getActivity(publicBoard.id(), PageRequest.of(0, 20)).getTotalElements());
    }

    @Test
    void invitationsExpirationAndRolePermissionsWork() {
        AuthResponse owner = authService.register(
                new RegisterRequest("team-owner@example.com", "password123", "Team Owner"));
        AuthResponse invitee = authService.register(
                new RegisterRequest("invitee@example.com", "password123", "Invitee"));

        authenticate(owner);
        var board = boardService.create(
                new CreateBoardRequest("Team board", "Collaboration", BoardVisibility.PRIVATE));

        var invitation = teamService.createInvitation(board.id(), BoardRole.EDITOR);
        assertEquals(BoardRole.EDITOR, invitation.role());
        assertEquals(64, invitation.token().length());

        authenticate(invitee);
        var member = teamService.acceptInvitation(invitation.token());
        assertEquals(BoardRole.EDITOR, member.role());
        assertThrows(ConflictException.class,
                () -> teamService.acceptInvitation(invitation.token()));

        authenticate(owner);
        assertThrows(ForbiddenException.class,
                () -> teamService.createInvitation(board.id(), BoardRole.OWNER));

        var expired = teamService.createInvitation(board.id(), BoardRole.VIEWER);
        var entity = invitationRepository.findByToken(expired.token()).orElseThrow();
        entity.setExpiresAt(Instant.now().minusSeconds(1));
        invitationRepository.save(entity);

        authenticate(invitee);
        assertThrows(ConflictException.class,
                () -> teamService.acceptInvitation(expired.token()));
    }

    @Test
    void onlyOwnersCanManageMembersRolesAndInvitations() {
        AuthResponse owner = authService.register(
                new RegisterRequest("permissions-owner@example.com", "password123", "Owner"));
        AuthResponse editor = authService.register(
                new RegisterRequest("permissions-editor@example.com", "password123", "Editor"));
        AuthResponse viewer = authService.register(
                new RegisterRequest("permissions-viewer@example.com", "password123", "Viewer"));

        authenticate(owner);
        var board = boardService.create(
                new CreateBoardRequest("Permissions board", null, BoardVisibility.PRIVATE));
        boardService.addMember(board.id(),
                new AddBoardMemberRequest("permissions-editor@example.com", BoardRole.EDITOR));
        boardService.addMember(board.id(),
                new AddBoardMemberRequest("permissions-viewer@example.com", BoardRole.VIEWER));
        var column = kanbanService.createColumn(board.id(), new ColumnRequest("Todo"));
        var card = kanbanService.createCard(board.id(), column.id(),
                new CardRequest("Existing card", null, CardPriority.MEDIUM));
        var members = boardService.listMembers(board.id());
        var editorMember = members.stream()
                .filter(member -> member.email().equals("permissions-editor@example.com"))
                .findFirst().orElseThrow();
        var viewerMember = members.stream()
                .filter(member -> member.email().equals("permissions-viewer@example.com"))
                .findFirst().orElseThrow();
        var invitation = teamService.createInvitation(board.id(), BoardRole.EDITOR);

        authenticate(editor);
        assertThrows(ForbiddenException.class, () -> boardService.addMember(board.id(),
                new AddBoardMemberRequest("permissions-viewer@example.com", BoardRole.VIEWER)));
        assertThrows(ForbiddenException.class,
                () -> boardService.removeMember(board.id(), viewerMember.id()));
        assertThrows(ForbiddenException.class,
                () -> teamService.removeMember(board.id(), viewerMember.id()));
        assertThrows(ForbiddenException.class, () -> teamService.updateMemberRole(
                board.id(), viewerMember.id(), new UpdateMemberRoleRequest(BoardRole.EDITOR)));
        assertThrows(ForbiddenException.class,
                () -> teamService.createInvitation(board.id(), BoardRole.VIEWER));
        assertThrows(ForbiddenException.class,
                () -> teamService.revokeInvitation(board.id(), invitation.id()));

        authenticate(viewer);
        assertThrows(ForbiddenException.class, () -> boardService.addMember(board.id(),
                new AddBoardMemberRequest("permissions-editor@example.com", BoardRole.EDITOR)));
        assertThrows(ForbiddenException.class,
                () -> boardService.removeMember(board.id(), editorMember.id()));
        assertThrows(ForbiddenException.class,
                () -> teamService.removeMember(board.id(), editorMember.id()));
        assertThrows(ForbiddenException.class, () -> teamService.updateMemberRole(
                board.id(), editorMember.id(), new UpdateMemberRoleRequest(BoardRole.VIEWER)));
        assertThrows(ForbiddenException.class,
                () -> teamService.createInvitation(board.id(), BoardRole.VIEWER));
        assertThrows(ForbiddenException.class,
                () -> teamService.revokeInvitation(board.id(), invitation.id()));

        authenticate(owner);
        var updatedMember = teamService.updateMemberRole(
                board.id(), editorMember.id(), new UpdateMemberRoleRequest(BoardRole.VIEWER));
        assertEquals(BoardRole.VIEWER, updatedMember.role());
        entityManager.flush();
        entityManager.clear();
        assertEquals(BoardRole.VIEWER, boardService.listMembers(board.id()).stream()
                .filter(member -> member.id().equals(editorMember.id()))
                .findFirst().orElseThrow().role());
    }

    @Test
    void memberRoleChangesApplyInBothDirectionsOverHttp() throws Exception {
        AuthResponse owner = authService.register(
                new RegisterRequest("http-permissions-owner@example.com", "password123", "Owner"));
        AuthResponse editor = authService.register(
                new RegisterRequest("http-permissions-editor@example.com", "password123", "Editor"));
        AuthResponse viewer = authService.register(
                new RegisterRequest("http-permissions-viewer@example.com", "password123", "Viewer"));

        authenticate(owner);
        var board = boardService.create(
                new CreateBoardRequest("HTTP permissions board", null, BoardVisibility.PRIVATE));
        var member = boardService.addMember(board.id(),
                new AddBoardMemberRequest("http-permissions-editor@example.com", BoardRole.EDITOR));
        var viewerMember = boardService.addMember(board.id(),
                new AddBoardMemberRequest("http-permissions-viewer@example.com", BoardRole.VIEWER));
        var column = kanbanService.createColumn(board.id(), new ColumnRequest("Todo"));
        var card = kanbanService.createCard(board.id(), column.id(),
                new CardRequest("Existing card", null, CardPriority.MEDIUM));

        mockMvc.perform(put("/api/boards/{boardId}/members/{memberId}/role", board.id(), viewerMember.id())
                        .header("Authorization", "Bearer " + editor.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"EDITOR\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/boards/{boardId}/members/{memberId}/role", board.id(), member.id())
                        .header("Authorization", "Bearer " + viewer.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"VIEWER\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/boards/{boardId}/members/{memberId}/role", board.id(), member.id())
                        .header("Authorization", "Bearer " + owner.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"VIEWER\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("VIEWER"));

        mockMvc.perform(get("/api/boards/{boardId}/kanban", board.id())
                        .header("Authorization", "Bearer " + editor.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.board.role").value("VIEWER"));

        mockMvc.perform(put("/api/boards/{boardId}/columns/{columnId}/cards/{cardId}",
                                board.id(), column.id(), card.id())
                        .header("Authorization", "Bearer " + editor.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Unauthorized edit\",\"description\":null,\"priority\":\"MEDIUM\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/boards/{boardId}/members/{memberId}/role", board.id(), member.id())
                        .header("Authorization", "Bearer " + owner.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"EDITOR\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("EDITOR"));

        mockMvc.perform(get("/api/boards/{boardId}/kanban", board.id())
                        .header("Authorization", "Bearer " + editor.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.board.role").value("EDITOR"));

        mockMvc.perform(put("/api/boards/{boardId}/columns/{columnId}/cards/{cardId}",
                                board.id(), column.id(), card.id())
                        .header("Authorization", "Bearer " + editor.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Authorized edit\",\"description\":null,\"priority\":\"MEDIUM\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Authorized edit"));

        mockMvc.perform(put("/api/boards/{boardId}/members/{memberId}/role", board.id(), member.id())
                        .header("Authorization", "Bearer " + owner.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"VIEWER\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("VIEWER"));

        mockMvc.perform(get("/api/boards/{boardId}/kanban", board.id())
                        .header("Authorization", "Bearer " + editor.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.board.role").value("VIEWER"));

        mockMvc.perform(put("/api/boards/{boardId}/columns/{columnId}/cards/{cardId}",
                                board.id(), column.id(), card.id())
                        .header("Authorization", "Bearer " + editor.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Unauthorized after downgrade\",\"description\":null,\"priority\":\"MEDIUM\"}"))
                .andExpect(status().isForbidden());
        authenticate(editor);
        assertThrows(ForbiddenException.class, () -> kanbanService.updateCard(
                board.id(), column.id(), card.id(),
                new CardRequest("Changed by downgraded editor", null, CardPriority.MEDIUM)));
        assertEquals(6, kanbanService.getBoard(board.id()).lastEventSequence());
    }

    private void authenticate(AuthResponse auth) {
        var principal = new User(
                auth.user().id().toString(),
                "",
                Collections.emptyList());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
    }
}
