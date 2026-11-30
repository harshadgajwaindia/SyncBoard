package com.backend.SyncBoard.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import com.backend.SyncBoard.board.dto.BoardEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers(disabledWithoutDocker = true)
class RedisBoardEventBusIntegrationTest {
    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379);

    @Test
    void forwardsPublishedEventsToASecondInstance() throws Exception {
        LettuceConnectionFactory connectionFactory = new LettuceConnectionFactory(
                new RedisStandaloneConfiguration(REDIS.getHost(), REDIS.getMappedPort(6379)));
        connectionFactory.afterPropertiesSet();
        connectionFactory.start();

        RedisTemplate<String, String> redisTemplate = new RedisTemplate<>();
        redisTemplate.setConnectionFactory(connectionFactory);
        redisTemplate.setKeySerializer(new StringRedisSerializer());
        redisTemplate.setValueSerializer(new StringRedisSerializer());
        redisTemplate.setHashKeySerializer(new StringRedisSerializer());
        redisTemplate.setHashValueSerializer(new StringRedisSerializer());
        redisTemplate.afterPropertiesSet();

        RedisMessageListenerContainer instanceOneListener = listener(connectionFactory);
        RedisMessageListenerContainer instanceTwoListener = listener(connectionFactory);
        SimpMessagingTemplate instanceOneMessaging = mock(SimpMessagingTemplate.class);
        SimpMessagingTemplate instanceTwoMessaging = mock(SimpMessagingTemplate.class);
        ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
        RedisBoardEventBus instanceOne = new RedisBoardEventBus(
                instanceOneListener, redisTemplate, instanceOneMessaging, objectMapper, "redis://test");
        RedisBoardEventBus instanceTwo = new RedisBoardEventBus(
                instanceTwoListener, redisTemplate, instanceTwoMessaging, objectMapper, "redis://test");
        CountDownLatch received = new CountDownLatch(1);
        doAnswer(invocation -> {
            BoardEvent event = invocation.getArgument(1);
            assertEquals("event-from-instance-one", event.eventId());
            received.countDown();
            return null;
        }).when(instanceTwoMessaging).convertAndSend(anyString(), any(BoardEvent.class));

        try {
            instanceOneListener.afterPropertiesSet();
            instanceTwoListener.afterPropertiesSet();
            instanceOneListener.start();
            instanceTwoListener.start();
            instanceOne.subscribe();
            instanceTwo.subscribe();
            BoardEvent event = new BoardEvent("event-from-instance-one", UUID.randomUUID(), 1,
                    BoardEvent.BoardEventType.CARD_CREATED, Instant.now(), null, null, null);

            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (received.getCount() > 0 && System.nanoTime() < deadline) {
                assertTrue(instanceOne.publish(event));
                received.await(100, TimeUnit.MILLISECONDS);
            }
            assertEquals(0, received.getCount());
        } finally {
            instanceOneListener.stop();
            instanceTwoListener.stop();
            connectionFactory.stop();
        }
    }

    private RedisMessageListenerContainer listener(LettuceConnectionFactory connectionFactory) {
        RedisMessageListenerContainer listener = new RedisMessageListenerContainer();
        listener.setConnectionFactory(connectionFactory);
        return listener;
    }
}
