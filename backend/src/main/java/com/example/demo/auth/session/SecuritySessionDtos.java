package com.example.demo.auth.session;

import java.util.List;

/** JSON contract for the account security-session endpoints. */
public final class SecuritySessionDtos {
    private SecuritySessionDtos() {
    }

    public record ListResponse(boolean currentTracked, List<SessionResponse> sessions) {
    }

    public record SessionResponse(String id, String device, String createdAt, String expiresAt,
            boolean current, String status) {
    }
}
