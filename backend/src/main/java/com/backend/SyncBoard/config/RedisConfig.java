package com.backend.SyncBoard.config;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import org.springframework.util.StringUtils;
import org.springframework.data.redis.connection.RedisPassword;
import com.fasterxml.jackson.databind.ObjectMapper;

@Configuration
public class RedisConfig {
    @Bean
    public ObjectMapper objectMapper() {
        return new ObjectMapper().findAndRegisterModules();
    }
    @Bean
    public RedisConnectionFactory redisConnectionFactory(@Value("${redis.url:}") String redisUrl) {
        if (!StringUtils.hasText(redisUrl)) {
            return new LettuceConnectionFactory(
                    new RedisStandaloneConfiguration("localhost", 6379),
                    LettuceClientConfiguration.defaultConfiguration());
        }
        java.net.URI uri = java.net.URI.create(redisUrl);
        String host = uri.getHost();
        int port = uri.getPort() > 0 ? uri.getPort() : ("rediss".equals(uri.getScheme()) ? 6380 : 6379);
        LettuceClientConfiguration.LettuceClientConfigurationBuilder builder =
                LettuceClientConfiguration.builder()
                        .commandTimeout(Duration.ofSeconds(3))
                        .shutdownTimeout(Duration.ofMillis(100));
        LettuceClientConfiguration clientConfiguration =
                "rediss".equals(uri.getScheme()) ? builder.useSsl().build() : builder.build();
        RedisStandaloneConfiguration configuration =
                new RedisStandaloneConfiguration(host, port);
        String userInfo = uri.getRawUserInfo();
        if (StringUtils.hasText(userInfo) && userInfo.contains(":")) {
            String username = java.net.URLDecoder.decode(
                    userInfo.substring(0, userInfo.indexOf(':')).replace("+", "%2B"),
                    java.nio.charset.StandardCharsets.UTF_8);
            String password = java.net.URLDecoder.decode(
                    userInfo.substring(userInfo.indexOf(':') + 1).replace("+", "%2B"),
                    java.nio.charset.StandardCharsets.UTF_8);
            configuration.setUsername(username);
            configuration.setPassword(RedisPassword.of(password));
        } else if (StringUtils.hasText(userInfo)) {
            configuration.setPassword(RedisPassword.of(java.net.URLDecoder.decode(
                    userInfo.replace("+", "%2B"), java.nio.charset.StandardCharsets.UTF_8)));
        }
        return new LettuceConnectionFactory(
                configuration, clientConfiguration);
    }

    @Bean
    public RedisTemplate<String, String> redisTemplate(RedisConnectionFactory connectionFactory) {
        RedisTemplate<String, String> template = new RedisTemplate<>();
        template.setConnectionFactory(connectionFactory);
        template.setKeySerializer(new StringRedisSerializer());
        template.setValueSerializer(new StringRedisSerializer());
        template.setHashKeySerializer(new StringRedisSerializer());
        template.setHashValueSerializer(new StringRedisSerializer());
        return template;
    }

    @Bean
    public RedisMessageListenerContainer redisMessageListenerContainer(
            RedisConnectionFactory connectionFactory) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        return container;
    }
}
