package com.backend.SyncBoard.config;

import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.backend.SyncBoard.board.entity.Board;
import com.backend.SyncBoard.board.repository.BoardMemberRepository;
import com.backend.SyncBoard.board.repository.BoardRepository;
import com.backend.SyncBoard.security.JwtService;
import com.backend.SyncBoard.security.AppUserDetailsService;
import com.backend.SyncBoard.common.exception.ForbiddenException;

@Component
public class WebSocketAuthorizationInterceptor implements ChannelInterceptor {
    private static final Logger logger = LoggerFactory.getLogger(WebSocketAuthorizationInterceptor.class);
    private static final Pattern BOARD_SUBSCRIPTION =
            Pattern.compile("^/topic/boards/([0-9a-fA-F-]+)/events/?$");

    private final JwtService jwtService;
    private final AppUserDetailsService userDetailsService;
    private final BoardRepository boardRepository;
    private final BoardMemberRepository boardMemberRepository;

    public WebSocketAuthorizationInterceptor(JwtService jwtService,
                                              AppUserDetailsService userDetailsService,
                                              BoardRepository boardRepository,
                                              BoardMemberRepository boardMemberRepository) {
        this.jwtService = jwtService;
        this.userDetailsService = userDetailsService;
        this.boardRepository = boardRepository;
        this.boardMemberRepository = boardMemberRepository;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor =
                MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || accessor.getCommand() == null) return message;

        if (StompCommand.CONNECT.equals(accessor.getCommand())) {
            String authorization = accessor.getFirstNativeHeader("Authorization");
            if (authorization == null || !authorization.startsWith("Bearer ")) {
                throw new ForbiddenException("WebSocket authentication required");
            }
            try {
                UUID userId = jwtService.extractUserId(authorization.substring(7));
                UserDetails principal = userDetailsService.loadUserByUsername(userId.toString());
                accessor.setUser(new UsernamePasswordAuthenticationToken(
                        principal, null, principal.getAuthorities()));
            } catch (RuntimeException exception) {
                logger.warn("Rejected WebSocket connection with invalid authentication");
                throw new ForbiddenException("Invalid WebSocket authentication");
            }
        }

        if (StompCommand.SUBSCRIBE.equals(accessor.getCommand())) {
            String destination = accessor.getDestination();
            Matcher matcher = destination == null ? null : BOARD_SUBSCRIPTION.matcher(destination);
            if (matcher == null || !matcher.matches()) {
                throw new ForbiddenException("Invalid board event destination");
            }
            UUID boardId = UUID.fromString(matcher.group(1));
            Board board = boardRepository.findById(boardId)
                    .orElseThrow(() -> new ForbiddenException("Board not found"));
            if (accessor.getUser() == null) {
                throw new ForbiddenException("WebSocket authentication required");
            }
            UUID userId = UUID.fromString(accessor.getUser().getName());
            boolean member = board.getOwner().getId().equals(userId)
                    || boardMemberRepository.findByBoardIdAndUserId(boardId, userId).isPresent();
            if (!member) {
                throw new ForbiddenException("You are not a board member");
            }
        }

        if (StompCommand.SEND.equals(accessor.getCommand())) {
            throw new ForbiddenException("WebSocket modifications are not supported");
        }
        return message;
    }
}
