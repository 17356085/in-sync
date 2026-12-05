package com.example.demo.auth.session;

import com.example.demo.user.repo.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ResponseStatusException;

/** Coordinates the persisted metadata for signed access-token sessions. */
@Service
public class AuthSessionService {
    public static final String DEFAULT_DEVICE_LABEL = "Unknown device";
    public static final Pattern SESSION_ID_PATTERN = Pattern.compile("[A-Za-z0-9_-]{43}");

    private static final int CLEANUP_BATCH_SIZE = 500;
    private static final Duration RETENTION = Duration.ofDays(30);

    private final AuthSessionRepository sessions;
    private final UserRepository users;

    public AuthSessionService(AuthSessionRepository sessions, UserRepository users) {
        this.sessions = sessions;
        this.users = users;
    }

    @Transactional
    public void register(String id, Long userId, long authVersion, Instant createdAt, Instant expiresAt) {
        if (!isCanonicalId(id)) {
            throw new IllegalArgumentException("session id is not canonical");
        }
        if (userId == null || userId <= 0 || authVersion < 0 || createdAt == null || expiresAt == null
                || !expiresAt.isAfter(createdAt)) {
            throw new IllegalArgumentException("invalid auth session metadata");
        }
        if (users.findByIdForAccountUpdate(userId).filter(user -> user.getAuthVersion() == authVersion).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "账号身份已变化，请重新登录");
        }
        sessions.save(new AuthSession(id, userId, authVersion, createdAt, expiresAt, currentDeviceLabel()));
    }

    public boolean isTracked(Long userId, String id) {
        return userId != null && userId > 0 && isCanonicalId(id) && sessions.existsByIdAndUserId(id, userId);
    }

    public List<AuthSession> listLatest(Long userId) {
        if (userId == null || userId <= 0) {
            return List.of();
        }
        return sessions.findTop50ByUserIdOrderByCreatedAtDesc(userId);
    }

    public long currentAuthVersion(Long userId) {
        return users.findAuthVersionById(userId).orElse(0L);
    }

    @Transactional
    public boolean revoke(Long userId, String id) {
        if (userId == null || userId <= 0 || !isCanonicalId(id)) {
            return false;
        }
        return sessions.revokeIfOwned(id, userId, Instant.now()) > 0;
    }

    /**
     * Retain session history for a bounded period, deleting at most one page per
     * run so a large backlog cannot turn a scheduler tick into an unbounded job.
     */
    @Scheduled(fixedDelayString = "${app.security.auth-sessions.cleanup-interval-ms:3600000}")
    @Transactional
    public void cleanupExpired() {
        Instant cutoff = Instant.now().minus(RETENTION);
        List<String> ids = sessions.findCleanupIds(cutoff, PageRequest.of(0, CLEANUP_BATCH_SIZE));
        if (!ids.isEmpty()) {
            sessions.deleteAllByIdInBatch(ids);
        }
    }

    public static boolean isCanonicalId(String id) {
        return id != null && SESSION_ID_PATTERN.matcher(id).matches();
    }

    public static String currentDeviceLabel() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (!(attributes instanceof ServletRequestAttributes servletAttributes)) {
            return DEFAULT_DEVICE_LABEL;
        }
        return deviceLabel(servletAttributes.getRequest());
    }

    public static String deviceLabel(HttpServletRequest request) {
        if (request == null) {
            return DEFAULT_DEVICE_LABEL;
        }
        return deviceLabel(request.getHeader("User-Agent"));
    }

    /** Maps a bounded User-Agent sample to a coarse browser/platform label. */
    public static String deviceLabel(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) {
            return DEFAULT_DEVICE_LABEL;
        }
        String bounded = userAgent.length() > 512 ? userAgent.substring(0, 512) : userAgent;
        String browser;
        if (bounded.contains("Edg/")) {
            browser = "Edge";
        } else if (bounded.contains("OPR/") || bounded.contains("Opera")) {
            browser = "Opera";
        } else if (bounded.contains("Firefox/")) {
            browser = "Firefox";
        } else if (bounded.contains("Chrome/") || bounded.contains("CriOS/")) {
            browser = "Chrome";
        } else if (bounded.contains("Safari/")) {
            browser = "Safari";
        } else {
            browser = null;
        }

        String platform;
        if (bounded.contains("Android")) {
            platform = "Android";
        } else if (bounded.contains("iPhone") || bounded.contains("iPad") || bounded.contains("iPod")) {
            platform = "iOS";
        } else if (bounded.contains("Windows")) {
            platform = "Windows";
        } else if (bounded.contains("Mac OS X") || bounded.contains("Macintosh")) {
            platform = "macOS";
        } else if (bounded.contains("Linux")) {
            platform = "Linux";
        } else {
            platform = null;
        }

        if (browser == null && platform == null) {
            return DEFAULT_DEVICE_LABEL;
        }
        if (browser == null) {
            return platform;
        }
        if (platform == null) {
            return browser;
        }
        return browser + " on " + platform;
    }
}
