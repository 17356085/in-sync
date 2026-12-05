package com.example.demo.auth;

import com.example.demo.auth.session.AuthSession;
import com.example.demo.auth.session.AuthSessionRepository;
import com.example.demo.user.repo.UserRepository;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class JwtTokenProviderTest {

    private static final String SECRET = "JwtTokenProviderTestSecret_0123456789";
    private static final String OTHER_SECRET = "JwtTokenProviderOtherSecret_0123456789";
    private static final String ISSUER = "MagicAlbum";

    private JwtTokenProvider provider;
    private SecretKey signingKey;
    private UserRepository userRepository;
    private AuthSessionRepository authSessionRepository;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        authSessionRepository = mock(AuthSessionRepository.class);
        when(userRepository.findAuthVersionById(42L)).thenReturn(Optional.of(0L));
        provider = new JwtTokenProvider(userRepository);
        ReflectionTestUtils.setField(provider, "secret", SECRET);
        ReflectionTestUtils.setField(provider, "issuer", ISSUER);
        ReflectionTestUtils.setField(provider, "ttlMinutes", 60L);
        provider.validateConfiguration();
        signingKey = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void obvious_change_this_template_is_rejected_without_exposing_its_value() {
        String placeholder = "LocalOnly_ChangeThis_To_A_Random_Secret_123456";
        ReflectionTestUtils.setField(provider, "secret", placeholder);
        assertThatThrownBy(provider::validateConfiguration)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining(placeholder);
    }

    @Test
    void generated_token_with_positive_subject_is_accepted() {
        String token = provider.generateToken(42L, "alice");

        assertThat(provider.getUserIdFromToken(token)).isEqualTo(42L);
    }

    @Test
    void generated_token_contains_a_canonical_sid_and_is_checked_against_its_row() {
        JwtTokenProvider strictProvider = strictProvider();
        String token = strictProvider.generateToken(42L, "alice");
        var claims = Jwts.parser().verifyWith(signingKey).requireIssuer(ISSUER).build()
                .parseSignedClaims(token).getPayload();

        assertThat(claims.get("sid", String.class)).matches("[A-Za-z0-9_-]{43}");
        assertThat(strictProvider.getSessionFromToken(token)).isNull();
    }

    @Test
    void tracked_token_is_rejected_when_the_row_is_revoked_or_owned_by_another_user() {
        JwtTokenProvider strictProvider = strictProvider();
        AuthSession persisted = new AuthSession("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA", 42L, 0L,
                Instant.now(), Instant.now().plusSeconds(60), "Chrome on Windows");
        String token = signedTokenWithSid("42", ISSUER, Date.from(Instant.now().plusSeconds(60)), signingKey,
                persisted.getId());
        when(authSessionRepository.findById(persisted.getId())).thenReturn(Optional.of(persisted));
        assertThat(strictProvider.getUserIdFromToken(token)).isEqualTo(42L);

        persisted.revoke(Instant.now());
        assertThat(strictProvider.getUserIdFromToken(token)).isNull();
    }

    @Test
    void revoking_one_device_does_not_invalidate_another_tracked_device() {
        JwtTokenProvider strictProvider = strictProvider();
        String first = strictProvider.generateToken(42L, "alice");
        String second = strictProvider.generateToken(42L, "alice");
        var parser = Jwts.parser().verifyWith(signingKey).requireIssuer(ISSUER).build();
        var firstClaims = parser.parseSignedClaims(first).getPayload();
        var secondClaims = parser.parseSignedClaims(second).getPayload();
        AuthSession firstRow = new AuthSession(firstClaims.get("sid", String.class), 42L, 0L,
                Instant.now(), firstClaims.getExpiration().toInstant(), "Chrome on Windows");
        AuthSession secondRow = new AuthSession(secondClaims.get("sid", String.class), 42L, 0L,
                Instant.now(), secondClaims.getExpiration().toInstant(), "Safari on iOS");
        when(authSessionRepository.findById(firstRow.getId())).thenReturn(Optional.of(firstRow));
        when(authSessionRepository.findById(secondRow.getId())).thenReturn(Optional.of(secondRow));

        assertThat(strictProvider.getUserIdFromToken(first)).isEqualTo(42L);
        assertThat(strictProvider.getUserIdFromToken(second)).isEqualTo(42L);
        firstRow.revoke(Instant.now());
        assertThat(strictProvider.getUserIdFromToken(first)).isNull();
        assertThat(strictProvider.getUserIdFromToken(second)).isEqualTo(42L);
    }

    @Test
    void tracked_token_for_a_foreign_owner_is_rejected() {
        JwtTokenProvider strictProvider = strictProvider();
        String sid = "CCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCC";
        String token = signedTokenWithSid("42", ISSUER, Date.from(Instant.now().plusSeconds(60)), signingKey, sid);
        when(authSessionRepository.findById(sid)).thenReturn(Optional.of(new AuthSession(sid, 99L, 0L,
                Instant.now(), Instant.now().plusSeconds(60), "Unknown device")));

        assertThat(strictProvider.getUserIdFromToken(token)).isNull();
    }

    @Test
    void auth_version_rotation_invalidates_every_old_tracked_token() {
        JwtTokenProvider strictProvider = strictProvider();
        String token = strictProvider.generateToken(42L, "alice", 0L);
        var claims = Jwts.parser().verifyWith(signingKey).requireIssuer(ISSUER).build()
                .parseSignedClaims(token).getPayload();
        String sid = claims.get("sid", String.class);
        when(authSessionRepository.findById(sid)).thenReturn(Optional.of(new AuthSession(sid, 42L, 0L,
                Instant.now(), claims.getExpiration().toInstant(), "Unknown device")));
        assertThat(strictProvider.getUserIdFromToken(token)).isEqualTo(42L);

        when(userRepository.findAuthVersionById(42L)).thenReturn(Optional.of(1L));
        assertThat(strictProvider.getUserIdFromToken(token)).isNull();
    }

    @Test
    void preexisting_token_without_auth_version_is_accepted_for_version_zero_account() {
        String token = signedToken("42", ISSUER, Date.from(Instant.now().plusSeconds(60)), signingKey);

        assertThat(provider.getUserIdFromToken(token)).isEqualTo(42L);
    }

    @Test
    void token_with_matching_auth_version_is_accepted() {
        String token = provider.generateToken(42L, "alice", 0L);

        assertThat(provider.getUserIdFromToken(token)).isEqualTo(42L);
    }

    @Test
    void token_with_mismatched_auth_version_is_rejected() {
        when(userRepository.findAuthVersionById(42L)).thenReturn(Optional.of(1L));
        String token = provider.generateToken(42L, "alice", 0L);

        assertThat(provider.getUserIdFromToken(token)).isNull();
    }

    @Test
    void token_for_missing_user_is_rejected() {
        when(userRepository.findAuthVersionById(42L)).thenReturn(Optional.empty());
        String token = provider.generateToken(42L, "alice", 0L);

        assertThat(provider.getUserIdFromToken(token)).isNull();
    }

    @Test
    void preexisting_token_is_rejected_for_nonzero_account_version() {
        when(userRepository.findAuthVersionById(42L)).thenReturn(Optional.of(1L));
        String token = signedToken("42", ISSUER, Date.from(Instant.now().plusSeconds(60)), signingKey);

        assertThat(provider.getUserIdFromToken(token)).isNull();
    }

    @Test
    void signed_token_without_expiration_is_rejected() {
        String token = signedToken("42", ISSUER, null, signingKey);

        assertThat(provider.getUserIdFromToken(token)).isNull();
    }

    @Test
    void expired_token_is_rejected() {
        String token = signedToken("42", ISSUER, Date.from(Instant.now().minusSeconds(1)), signingKey);

        assertThat(provider.getUserIdFromToken(token)).isNull();
    }

    @Test
    void token_with_wrong_issuer_is_rejected() {
        String token = signedToken("42", "OtherIssuer", Date.from(Instant.now().plusSeconds(60)), signingKey);

        assertThat(provider.getUserIdFromToken(token)).isNull();
    }

    @Test
    void token_with_wrong_signature_is_rejected() {
        SecretKey otherKey = Keys.hmacShaKeyFor(OTHER_SECRET.getBytes(StandardCharsets.UTF_8));
        String token = signedToken("42", ISSUER, Date.from(Instant.now().plusSeconds(60)), otherKey);

        assertThat(provider.getUserIdFromToken(token)).isNull();
    }

    @Test
    void token_with_non_positive_subject_is_rejected() {
        String zeroSubject = signedToken("0", ISSUER, Date.from(Instant.now().plusSeconds(60)), signingKey);
        String negativeSubject = signedToken("-1", ISSUER, Date.from(Instant.now().plusSeconds(60)), signingKey);

        assertThat(provider.getUserIdFromToken(zeroSubject)).isNull();
        assertThat(provider.getUserIdFromToken(negativeSubject)).isNull();
    }

    private String signedToken(String subject, String tokenIssuer, Date expiration, SecretKey key) {
        var builder = Jwts.builder()
                .subject(subject)
                .issuer(tokenIssuer)
                .issuedAt(Date.from(Instant.now()));
        if (expiration != null) {
            builder.expiration(expiration);
        }
        return builder.signWith(key).compact();
    }

    private String signedTokenWithSid(String subject, String tokenIssuer, Date expiration, SecretKey key, String sid) {
        return Jwts.builder()
                .subject(subject)
                .issuer(tokenIssuer)
                .issuedAt(Date.from(Instant.now()))
                .expiration(expiration)
                .claim("authVersion", 0L)
                .claim("sid", sid)
                .signWith(key)
                .compact();
    }

    private JwtTokenProvider strictProvider() {
        JwtTokenProvider strict = new JwtTokenProvider(userRepository, null, authSessionRepository);
        ReflectionTestUtils.setField(strict, "secret", SECRET);
        ReflectionTestUtils.setField(strict, "issuer", ISSUER);
        ReflectionTestUtils.setField(strict, "ttlMinutes", 60L);
        strict.validateConfiguration();
        return strict;
    }

}
