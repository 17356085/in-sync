package com.example.demo.auth;

import com.example.demo.auth.session.AuthSession;
import com.example.demo.auth.session.AuthSessionRepository;
import com.example.demo.auth.session.AuthSessionService;
import com.example.demo.user.repo.UserRepository;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Date;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
public class JwtTokenProvider {

    private static final String AUTH_VERSION_CLAIM = "authVersion";
    private static final String SESSION_ID_CLAIM = "sid";

    private static final Set<String> INSECURE_SECRETS = Set.of(
            "",
            "change-me",
            "MagicAlbumDevSecretKey_ChangeMe_PleaseReplace_0123456789ABCDEF0123456789"
    );

    @Value("${app.security.jwt.secret:}")
    private String secret;

    @Value("${app.security.jwt.issuer:MagicAlbum}")
    private String issuer;

    @Value("${app.security.jwt.access-token-ttl-minutes:60}")
    private long ttlMinutes;

    private final UserRepository userRepository;
    private final AuthSessionService authSessionService;
    private final AuthSessionRepository authSessionRepository;
    private final SecureRandom secureRandom = new SecureRandom();

    /**
     * Test-only construction path for standalone token tests that do not have a repository.
     * The Spring-managed bean uses the repository-injected constructor below.
     */
    public JwtTokenProvider() {
        this(null, null, null);
    }

    /** Test-compatible constructor for callers that only need auth-version validation. */
    public JwtTokenProvider(UserRepository userRepository) {
        this(userRepository, null, null);
    }

    @Autowired
    public JwtTokenProvider(UserRepository userRepository, AuthSessionService authSessionService,
            AuthSessionRepository authSessionRepository) {
        this.userRepository = userRepository;
        this.authSessionService = authSessionService;
        this.authSessionRepository = authSessionRepository;
    }

    @PostConstruct
    public void validateConfiguration() {
        String normalizedSecret = secret == null ? "" : secret.trim();
        if (!StringUtils.hasText(normalizedSecret) || INSECURE_SECRETS.contains(normalizedSecret)
                || isObviousPlaceholder(normalizedSecret)) {
            throw new IllegalStateException("JWT secret 未配置或仍为默认弱密钥，请通过 app.security.jwt.secret 或 JWT_SECRET 显式设置");
        }
        if (normalizedSecret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("JWT secret 长度不足，至少需要 32 字节");
        }
        if (!StringUtils.hasText(issuer) || issuer.trim().length() < 3
                || issuer.trim().length() > 128
                || issuer.trim().chars().anyMatch(Character::isWhitespace)
                || "default".equalsIgnoreCase(issuer.trim())
                || "change-me".equalsIgnoreCase(issuer.trim())) {
            throw new IllegalStateException("JWT issuer 未配置或无效，请通过 JWT_ISSUER 显式设置");
        }
        if (ttlMinutes <= 0 || ttlMinutes > 1440) {
            throw new IllegalStateException("JWT access token 有效期不合理，建议设置在 1 到 1440 分钟之间");
        }
    }

    private SecretKey getKey() {
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    public String generateToken(Long userId, String username) {
        long authVersion = userRepository == null
                ? 0L
                : userRepository.findAuthVersionById(userId).orElse(0L);
        return generateToken(userId, username, authVersion);
    }

    public String generateToken(Long userId, String username, long authVersion) {
        if (authVersion < 0) {
            throw new IllegalArgumentException("authVersion must not be negative");
        }
        if (userId == null || userId <= 0) {
            throw new IllegalArgumentException("userId must be positive");
        }
        Instant now = Instant.now();
        Instant exp = Instant.ofEpochSecond(now.getEpochSecond() + ttlMinutes * 60);
        String sessionId = generateSessionId();
        String token = Jwts.builder()
                .subject(String.valueOf(userId))
                .issuer(issuer)
                .issuedAt(Date.from(now))
                .expiration(Date.from(exp))
                .claim("username", username)
                .claim(AUTH_VERSION_CLAIM, authVersion)
                .claim(SESSION_ID_CLAIM, sessionId)
                .signWith(getKey())
                .compact();
        if (authSessionService != null) {
            // Persist before returning the bearer token. A token whose row could
            // not be written must never reach a client in the managed runtime.
            authSessionService.register(sessionId, userId, authVersion, now, exp);
        }
        return token;
    }

    public Long getUserIdFromToken(String token) {
        AuthenticatedSession session = getAuthenticatedSessionFromToken(token);
        return session == null ? null : session.session().userId();
    }

    public Session getSessionFromToken(String token) {
        AuthenticatedSession authenticated = getAuthenticatedSessionFromToken(token);
        return authenticated == null ? null : authenticated.session();
    }

    /** Parses and validates a bearer token once, including the persisted sid when present. */
    public AuthenticatedSession getAuthenticatedSessionFromToken(String token) {
        try {
            var claims = Jwts.parser()
                    .verifyWith(getKey())
                    .requireIssuer(issuer.trim())
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            String sub = claims.getSubject();
            if (claims.getExpiration() == null || sub == null) {
                return null;
            }
            long userId = Long.parseLong(sub);
            if (userId <= 0) {
                return null;
            }
            Long tokenAuthVersion = readAuthVersion(claims.get(AUTH_VERSION_CLAIM));
            if (tokenAuthVersion == null || tokenAuthVersion < 0) {
                return null;
            }
            if (userRepository != null) {
                Long currentAuthVersion = userRepository.findAuthVersionById(userId).orElse(null);
                if (currentAuthVersion == null || currentAuthVersion.longValue() != tokenAuthVersion) {
                    return null;
                }
            }
            long expiresAt = claims.getExpiration().toInstant().getEpochSecond();
            boolean hasSessionId = claims.containsKey(SESSION_ID_CLAIM);
            Object rawSessionId = claims.get(SESSION_ID_CLAIM);
            String sessionId = null;
            if (hasSessionId) {
                if (!(rawSessionId instanceof String candidate)
                        || !AuthSessionService.isCanonicalId(candidate)) {
                    return null;
                }
                sessionId = candidate;
                if (authSessionRepository != null) {
                    AuthSession persisted = authSessionRepository.findById(candidate).orElse(null);
                    if (persisted == null
                            || !Objects.equals(persisted.getUserId(), userId)
                            || persisted.getAuthVersion() != tokenAuthVersion
                            || persisted.getRevokedAt() != null
                            || persisted.getExpiresAt() == null
                            || persisted.getExpiresAt().getEpochSecond() != expiresAt
                            || !persisted.getExpiresAt().isAfter(Instant.now())) {
                        return null;
                    }
                }
            }
            return new AuthenticatedSession(new Session(userId, expiresAt), sessionId);
        } catch (Exception e) {
            return null;
        }
    }

    private String generateSessionId() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private Long readAuthVersion(Object rawAuthVersion) {
        if (rawAuthVersion == null) {
            // Tokens issued before authVersion was introduced are valid for version-zero accounts.
            return 0L;
        }
        if (!(rawAuthVersion instanceof Number number)) {
            return null;
        }
        long version = number.longValue();
        return number.doubleValue() == version ? version : null;
    }

    public record Session(long userId, long expiresAt) {}

    /** Internal authentication details; never serialized as the Session API payload. */
    public record AuthenticatedSession(Session session, String sessionId) {}

    private boolean isObviousPlaceholder(String value) {
        String normalized = value.toLowerCase(Locale.ROOT);
        return normalized.contains("change_me")
                || normalized.contains("changethis")
                || normalized.contains("change-me")
                || normalized.contains("replace_me")
                || normalized.contains("replace-me")
                || normalized.contains("devsecret")
                || value.chars().distinct().count() < 3;
    }
}
