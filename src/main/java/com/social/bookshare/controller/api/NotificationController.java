package com.social.bookshare.controller.api;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

	private final Map<Long, SseEmitter> emitters = new ConcurrentHashMap<>();
	
	@GetMapping(value = "/subscribe/{userId}", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	public SseEmitter subscribe(@PathVariable Long userId,
            @org.springframework.security.core.annotation.AuthenticationPrincipal com.social.bookshare.config.security.PrincipalDetails principal) {
        if (principal == null) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.UNAUTHORIZED);
        if (!java.util.Objects.equals(userId,principal.getId()))
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN);
        SseEmitter emitter = new SseEmitter(60 * 60 * 1000L); // Set expiration time to 1 hour
        emitters.put(userId, emitter);

        // Remove from Map when connection is terminated or timed out
        emitter.onCompletion(() -> emitters.remove(userId));
        emitter.onTimeout(() -> emitters.remove(userId));

        // Send first event on connection (dummies)
        try {
            emitter.send(SseEmitter.event().name("connect").data("connected!"));
        } catch (IOException e) {
            emitters.remove(userId);
        }

        return emitter;
	}
	
	// Actual notification sending method (call by NotificationListener)
    public void sendToUser(Long userId, Object data) {
        SseEmitter emitter = emitters.get(userId);
        if (emitter != null) {
            try {
                var event=SseEmitter.event().name("notification").data(data);
                if(data instanceof com.social.bookshare.dto.NotificationMessage message && message.getEventId()!=null)
                    event.id(message.getEventId());
                emitter.send(event);
            } catch (IOException e) {
                emitters.remove(userId);
            }
        }
    }
}
