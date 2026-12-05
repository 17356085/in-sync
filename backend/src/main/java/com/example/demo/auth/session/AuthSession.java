package com.example.demo.auth.session;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Server-side metadata for a project-issued access token.
 *
 * <p>The id is the random sid claim from the signed JWT. No bearer token,
 * token fingerprint, user-agent string, or other raw request data is stored.</p>
 */
@Entity
@Table(name = "auth_sessions")
public class AuthSession {
    @Id
    @Column(name = "id", nullable = false, length = 64)
    private String id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "auth_version", nullable = false)
    private long authVersion;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "device_label", nullable = false, length = 64)
    private String deviceLabel;

    protected AuthSession() {
    }

    public AuthSession(String id, Long userId, long authVersion, Instant createdAt, Instant expiresAt,
            String deviceLabel) {
        this.id = id;
        this.userId = userId;
        this.authVersion = authVersion;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
        this.deviceLabel = deviceLabel;
    }

    public String getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public long getAuthVersion() {
        return authVersion;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getRevokedAt() {
        return revokedAt;
    }

    public String getDeviceLabel() {
        return deviceLabel;
    }

    public void revoke(Instant at) {
        if (revokedAt == null) {
            revokedAt = at;
        }
    }
}
