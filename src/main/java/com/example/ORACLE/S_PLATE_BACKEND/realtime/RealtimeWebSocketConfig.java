package com.example.ORACLE.S_PLATE_BACKEND.realtime;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

import java.util.Arrays;

@Configuration
@EnableWebSocket
public class RealtimeWebSocketConfig implements WebSocketConfigurer {

    private final RealtimeWebSocketHandler handler;
    private final RealtimeWebSocketHandshakeInterceptor handshakeInterceptor;

    @Value("${app.cors.allowed-origins:http://localhost:3000,http://localhost:8080,http://10.0.2.2:8080}")
    private String allowedOriginsRaw;

    public RealtimeWebSocketConfig(RealtimeWebSocketHandler handler,
                                   RealtimeWebSocketHandshakeInterceptor handshakeInterceptor) {
        this.handler = handler;
        this.handshakeInterceptor = handshakeInterceptor;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        String[] origins = Arrays.stream(allowedOriginsRaw.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty() && !"*".equals(s))
                .toArray(String[]::new);

        registry.addHandler(handler, "/ws/events")
                .addInterceptors(handshakeInterceptor)
                .setAllowedOrigins(origins.length > 0 ? origins : new String[]{"http://localhost:8080"});
    }
}
