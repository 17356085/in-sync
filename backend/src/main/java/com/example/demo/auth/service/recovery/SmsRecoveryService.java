package com.example.demo.auth.service.recovery;

import com.example.demo.auth.dto.AuthCodeStartResponse;
import com.example.demo.auth.service.otp.CognitoOtpAuthService;
import com.example.demo.user.entity.User;
import com.example.demo.user.repo.UserRepository;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Verifies an already-owned phone for sensitive account operations.
 *
 * <p>The SMS code remains with Cognito. This service persists only the provider session and
 * stamps which bind that session to the account's phone and credentials.</p>
 */
@Service
public class SmsRecoveryService {
    private static final int MAX_EXPIRY_SECONDS = 600;
    private static final int MAX_ATTEMPTS = 5;
    private static final String INVALID_CODE = "验证码无效或已过期，请重新获取";

    private final UserRepository users;
    private final AccountPhoneChallengeRepository challenges;
    private final CognitoOtpAuthService verification;
    private final AccountCredentialProof accountProof;
    private final TransactionTemplate transactions;

    public SmsRecoveryService(UserRepository users, AccountPhoneChallengeRepository challenges,
            CognitoOtpAuthService verification, AccountCredentialProof accountProof,
            PlatformTransactionManager transactionManager) {
        this.users = users;
        this.challenges = challenges;
        this.verification = verification;
        this.accountProof = accountProof;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    public void requestExportVerification(Long userId) {
        requestSensitiveVerification(userId, Purpose.EXPORT);
    }

    public void requestClosureVerification(Long userId) {
        requestSensitiveVerification(userId, Purpose.CLOSE);
    }

    public long verifyExportCode(Long userId, String code) {
        return verifySensitiveCode(userId, Purpose.EXPORT, code);
    }

    public long verifyClosureCode(Long userId, String code) {
        return verifySensitiveCode(userId, Purpose.CLOSE, code);
    }

    /** Sends an identity proof to the account's already verified phone before a contact rebind. */
    public void requestContactIdentity(Long userId, String target) {
        requestSensitiveVerification(userId, contactPurpose(target));
    }

    /** Consumes the target-scoped identity proof and returns the credential proof it established. */
    public AccountCredentialProof.CredentialProof verifyContactIdentityCode(Long userId, String target, String code) {
        return verifySensitiveProof(userId, contactPurpose(target), code);
    }

    private void requestSensitiveVerification(Long userId, Purpose purpose) {
        RequestContext context = transactions.execute(status -> {
            User account = lockUser(userId);
            requireVerifiedPhone(account);
            return new RequestContext(account.getPhone(), accountProof.credentialStamp(account));
        });

        AuthCodeStartResponse provider = verification.startPhoneOwnershipChallenge(context.phone());
        String session = provider == null ? "" : provider.getSession();
        long providerExpiry = provider == null ? 0 : provider.getExpireSeconds();
        if (trimToEmpty(session).isBlank() || session.length() > 2048 || providerExpiry <= 0) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "手机验证码服务暂不可用");
        }

        long expiresAt = Instant.now().getEpochSecond() + Math.min(providerExpiry, MAX_EXPIRY_SECONDS);
        if (expiresAt <= Instant.now().getEpochSecond()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "手机验证码服务暂不可用");
        }
        String operationId = UUID.randomUUID().toString();
        String key = challengeKey(userId, purpose);
        transactions.executeWithoutResult(status -> {
            User current = lockUser(userId);
            if (!context.phone().equals(current.getPhone())
                    || !current.isPhoneVerified()
                    || !context.credentialStamp().equals(accountProof.credentialStamp(current))) {
                throw invalidCode();
            }
            challenges.save(new AccountPhoneChallenge(key, userId, purpose.name(), operationId,
                    accountProof.contactStamp(context.phone()), context.credentialStamp(), session, expiresAt,
                    MAX_ATTEMPTS));
        });
    }

    private long verifySensitiveCode(Long userId, Purpose purpose, String code) {
        return verifySensitiveProof(userId, purpose, code).authVersion();
    }

    private AccountCredentialProof.CredentialProof verifySensitiveProof(Long userId, Purpose purpose, String code) {
        String candidate = trimToEmpty(code);
        if (!candidate.matches("[0-9]{4,10}")) {
            throw invalidCode();
        }

        Attempt attempt = transactions.execute(status -> {
            User account = lockUser(userId);
            AccountPhoneChallenge challenge = challenges.findById(challengeKey(userId, purpose)).orElse(null);
            if (!validFor(challenge, account, purpose) || challenge.remainingAttempts <= 0) {
                if (challenge != null && (challenge.expiresAt <= Instant.now().getEpochSecond()
                        || !validStamps(challenge, account))) {
                    challenges.delete(challenge);
                }
                return null;
            }
            challenge.remainingAttempts--;
            return new Attempt(challenge.operationId, challenge.providerSession, account.getPhone());
        });
        if (attempt == null) {
            throw invalidCode();
        }

        try {
            verification.verifyPhoneOwnership(attempt.phone(), candidate, attempt.providerSession());
        } catch (ResponseStatusException providerError) {
            if (providerError.getStatusCode().value() == HttpStatus.UNAUTHORIZED.value()) {
                removeIfExhausted(userId, purpose, attempt.operationId());
                throw invalidCode();
            }
            throw providerError;
        }

        AccountCredentialProof.CredentialProof credential = transactions.execute(status -> {
            User account = lockUser(userId);
            AccountPhoneChallenge challenge = challenges.findById(challengeKey(userId, purpose)).orElse(null);
            if (!validFor(challenge, account, purpose)
                    || !attempt.operationId().equals(challenge.operationId)) {
                return null;
            }
            challenges.delete(challenge);
            return new AccountCredentialProof.CredentialProof(account.getAuthVersion(),
                    accountProof.credentialStamp(account));
        });
        if (credential == null) {
            throw invalidCode();
        }
        return credential;
    }

    private void removeIfExhausted(Long userId, Purpose purpose, String operationId) {
        transactions.executeWithoutResult(status -> {
            User account = lockUser(userId);
            AccountPhoneChallenge challenge = challenges.findById(challengeKey(userId, purpose)).orElse(null);
            if (challenge != null && operationId.equals(challenge.operationId) && challenge.remainingAttempts <= 0) {
                challenges.delete(challenge);
            }
        });
    }

    @Scheduled(fixedDelay = 3_600_000, initialDelay = 3_600_000)
    void clearExpiredChallenges() {
        transactions.executeWithoutResult(status -> challenges.deleteExpired(Instant.now().getEpochSecond()));
    }

    private User lockUser(Long userId) {
        return users.findByIdForAccountUpdate(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "账号不可用"));
    }

    private void requireVerifiedPhone(User account) {
        if (!account.isPhoneVerified() || trimToEmpty(account.getPhone()).isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请使用当前密码，或先验证手机号");
        }
    }

    private boolean validFor(AccountPhoneChallenge challenge, User account, Purpose purpose) {
        return challenge != null
                && purpose.name().equals(challenge.purpose)
                && challenge.expiresAt > Instant.now().getEpochSecond()
                && validStamps(challenge, account)
                && !trimToEmpty(challenge.providerSession).isBlank();
    }

    private boolean validStamps(AccountPhoneChallenge challenge, User account) {
        return account.isPhoneVerified()
                && !trimToEmpty(account.getPhone()).isBlank()
                && challenge.contactStamp.equals(accountProof.contactStamp(account.getPhone()))
                && challenge.credentialStamp.equals(accountProof.credentialStamp(account));
    }

    private static String challengeKey(Long userId, Purpose purpose) {
        return purpose.name() + ":" + userId;
    }

    private static String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    private static ResponseStatusException invalidCode() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, INVALID_CODE);
    }

    private static Purpose contactPurpose(String target) {
        return switch (target == null ? "" : target.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "email" -> Purpose.CHANGE_EMAIL;
            case "phone" -> Purpose.CHANGE_PHONE;
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "联系方式目标无效");
        };
    }

    private enum Purpose { EXPORT, CLOSE, CHANGE_EMAIL, CHANGE_PHONE }

    private record RequestContext(String phone, String credentialStamp) {}

    private record Attempt(String operationId, String providerSession, String phone) {}
}
