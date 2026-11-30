package com.backend.SyncBoard.config;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import com.backend.SyncBoard.board.entity.Board;
import com.backend.SyncBoard.board.repository.BoardMemberRepository;
import com.backend.SyncBoard.board.repository.BoardRepository;
import com.backend.SyncBoard.common.exception.ForbiddenException;
import com.backend.SyncBoard.security.AppUserDetailsService;
import com.backend.SyncBoard.security.JwtService;
import com.backend.SyncBoard.user.entity.User;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UserDetails;

class WebSocketAuthorizationInterceptorTest {
    private final JwtService jwtService = new JwtService(
            "test-secret-test-secret-test-secret-test-secret", 3600000);
    private final AppUserDetailsService userDetailsService = mock(AppUserDetailsService.class);
    private final BoardRepository boardRepository = mock(BoardRepository.class);
    private final BoardMemberRepository boardMemberRepository = mock(BoardMemberRepository.class);
    private final WebSocketAuthorizationInterceptor interceptor = new WebSocketAuthorizationInterceptor(
            jwtService, userDetailsService, boardRepository, boardMemberRepository);

    @Test
    void authenticatesConnectAndRejectsBoardSubscriptionByNonMember() {
        UUID userId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        UUID boardId = UUID.randomUUID();
        UserDetails principal = org.springframework.security.core.userdetails.User
                .withUsername(userId.toString()).password("").authorities("USER").build();
        when(userDetailsService.loadUserByUsername(userId.toString())).thenReturn(principal);

        StompHeaderAccessor connect = StompHeaderAccessor.create(StompCommand.CONNECT);
        connect.addNativeHeader("Authorization", "Bearer " + jwtService.generateToken(userId, "user@example.com"));
        connect.setLeaveMutable(true);
        interceptor.preSend(message(connect), null);
        assertNotNull(connect.getUser());

        User owner = new User();
        owner.setId(ownerId);
        Board board = new Board();
        board.setOwner(owner);
        when(boardRepository.findById(boardId)).thenReturn(Optional.of(board));
        when(boardMemberRepository.findByBoardIdAndUserId(boardId, userId)).thenReturn(Optional.empty());

        StompHeaderAccessor subscribe = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        subscribe.setDestination("/topic/boards/" + boardId + "/events");
        subscribe.setUser(new UsernamePasswordAuthenticationToken(
                principal, null, principal.getAuthorities()));

        assertThrows(ForbiddenException.class, () -> interceptor.preSend(message(subscribe), null));
    }

    @Test
    void rejectsUnauthenticatedConnect() {
        StompHeaderAccessor connect = StompHeaderAccessor.create(StompCommand.CONNECT);
        assertThrows(ForbiddenException.class, () -> interceptor.preSend(message(connect), null));
    }

    private Message<byte[]> message(StompHeaderAccessor accessor) {
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }
}
