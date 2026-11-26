package com.example.demo.auth.controller;

import com.example.demo.auth.JwtTokenProvider.AuthenticatedSession;
import com.example.demo.auth.session.AuthSession;
import com.example.demo.auth.session.AuthSessionService;
import com.example.demo.auth.session.SecuritySessionDtos.ListResponse;
import com.example.demo.auth.session.SecuritySessionDtos.SessionResponse;
import java.time.Instant;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/users/me/security/sessions")
public class SecuritySessionsController {
    private final AuthSessionService sessionService;

    public SecuritySessionsController(AuthSessionService sessionService) {
        this.sessionService = sessionService;
    }

    @GetMapping
    public ResponseEntity<ListResponse> list() {
        Long userId = requiredUserId();
        AuthenticatedSession current = currentAuthentication();
        String currentId = current == null ? null : current.sessionId();
        boolean currentTracked = currentId != null && sessionService.isTracked(userId, currentId);
        long currentAuthVersion = sessionService.currentAuthVersion(userId);
        Instant now = Instant.now();
        List<SessionResponse> rows = sessionService.listLatest(userId).stream()
                .map(session -> toResponse(session, currentId, currentAuthVersion, now))
                .toList();
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore().cachePrivate())
                .body(new ListResponse(currentTracked, rows));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> revoke(@PathVariable String id) {
        Long userId = requiredUserId();
        return sessionService.revoke(userId, id)
                ? ResponseEntity.noContent().build()
                : ResponseEntity.notFound().build();
    }

    @DeleteMapping("/current")
    public ResponseEntity<Void> revokeCurrent() {
        Long userId = requiredUserId();
        AuthenticatedSession current = currentAuthentication();
        if (current != null && current.sessionId() != null) {
            sessionService.revoke(userId, current.sessionId());
        }
        return ResponseEntity.noContent().build();
    }

    private SessionResponse toResponse(AuthSession session, String currentId, long currentAuthVersion, Instant now) {
        String status = session.getRevokedAt() != null || session.getAuthVersion() != currentAuthVersion
                ? "revoked"
                : session.getExpiresAt().isAfter(now) ? "active" : "expired";
        return new SessionResponse(
                session.getId(),
                session.getDeviceLabel(),
                session.getCreatedAt().toString(),
                session.getExpiresAt().toString(),
                session.getId().equals(currentId),
                status
        );
    }

    private Long requiredUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof Long userId) || userId <= 0) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "未登录");
        }
        return userId;
    }

    private AuthenticatedSession currentAuthentication() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getDetails() instanceof AuthenticatedSession session)) {
            return null;
        }
        return session;
    }
}
