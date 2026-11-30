package com.backend.SyncBoard.config;

import java.util.UUID;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.backend.SyncBoard.board.dto.BoardEvent;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.annotation.PostConstruct;

@Service
public class RedisBoardEventBus {
    private static final Logger logger = LoggerFactory.getLogger(RedisBoardEventBus.class);
    public static final String CHANNEL = "syncboard:board-events";

    private final RedisMessageListenerContainer listenerContainer;
    private final org.springframework.data.redis.core.RedisTemplate<String, String> redisTemplate;
    private final SimpMessagingTemplate messagingTemplate;
    private final ObjectMapper objectMapper;
    private final boolean enabled;

    public RedisBoardEventBus(RedisMessageListenerContainer listenerContainer,
                              org.springframework.data.redis.core.RedisTemplate<String, String> redisTemplate,
                              SimpMessagingTemplate messagingTemplate,
                              ObjectMapper objectMapper,
                              @Value("${redis.url:}") String redisUrl) {
        this.listenerContainer = listenerContainer;
        this.redisTemplate = redisTemplate;
        this.messagingTemplate = messagingTemplate;
        this.objectMapper = objectMapper;
        this.enabled = StringUtils.hasText(redisUrl);
    }

    @PostConstruct
    void subscribe() {
        if (!enabled) return;
        MessageListener listener = (message, pattern) -> {
            try {
                BoardEvent event = objectMapper.readValue(message.getBody(), BoardEvent.class);
                messagingTemplate.convertAndSend(
                        "/topic/boards/" + event.boardId() + "/events",
                        event);
            } catch (Exception ignored) {
                logger.warn("Unable to decode a Redis board event", ignored);
            }
        };
        listenerContainer.addMessageListener(listener, new ChannelTopic(CHANNEL));
    }

    public boolean publish(BoardEvent event) {
        if (!enabled) return false;
        try {
            String payload = objectMapper.writeValueAsString(event);
            redisTemplate.convertAndSend(CHANNEL, payload);
            return true;
        } catch (Exception exception) {
            logger.warn("Unable to publish board event {} to Redis", event.eventId(), exception);
            return false;
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void heartbeat(UUID boardId, UUID userId, String sessionId, String displayName) {
        if (!enabled) return;
        try {
            String key = "syncboard:presence:" + boardId + ":" + userId + ":" + sessionId;
            redisTemplate.opsForValue().set(key, displayName, java.time.Duration.ofSeconds(30));
        } catch (Exception ignored) {
            logger.debug("Unable to update Redis presence for board {}", boardId, ignored);
        }
    }

    public void removePresence(UUID boardId, UUID userId, String sessionId) {
        if (!enabled) return;
        try {
            redisTemplate.delete(
                    "syncboard:presence:" + boardId + ":" + userId + ":" + sessionId);
        } catch (Exception ignored) {
            logger.debug("Unable to remove Redis presence for board {}", boardId, ignored);
        }
    }

    public List<PresenceEntry> listPresence(UUID boardId) {
            if (!enabled) return List.of();
            try {
                String pattern = "syncboard:presence:" + boardId + ":*";
                var keys = redisTemplate.keys(pattern);
                if (keys == null || keys.isEmpty()) return List.of();
                Map<String, PresenceEntry> users = new HashMap<>();
                for (String key : keys) {
                    String[] parts = key.split(":", 5);
                    if (parts.length < 5) continue;
                    String userId = parts[3];
                    String displayName = redisTemplate.opsForValue().get(key);
                    if (displayName == null) continue;
                    PresenceEntry entry = users.get(userId);
                    if (entry == null) {
                        users.put(userId, new PresenceEntry(UUID.fromString(userId), displayName, 1));
                    } else {
                        users.put(userId, new PresenceEntry(
                                entry.userId(), entry.displayName(), entry.sessionCount() + 1));
                    }
                }
                return new ArrayList<>(users.values());
            } catch (Exception exception) {
                logger.debug("Unable to read Redis presence for board {}", boardId, exception);
                return List.of();
            }
    }
    
    public record PresenceEntry(UUID userId, String displayName, int sessionCount) {}
}
