package com.example.demo.auth.service.recovery;

import com.example.demo.auth.service.otp.CognitoOtpAuthService;
import com.example.demo.user.entity.User;
import com.example.demo.user.repo.UserRepository;
import java.time.Instant;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PhoneContactService {
    private final UserRepository users;
    private final AccountPhoneChangeRepository changes;
    private final CognitoOtpAuthService verification;
    private final AccountCredentialProof accountProof;
    private final TransactionTemplate transactions;

    public PhoneContactService(UserRepository users, AccountPhoneChangeRepository changes,
            CognitoOtpAuthService verification, AccountCredentialProof accountProof,
            PlatformTransactionManager transactionManager) {
        this.users = users;
        this.changes = changes;
        this.verification = verification;
        this.accountProof = accountProof;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    public void requestChange(Long userId, String phone, String currentPassword) {
        requestChange(userId, phone, accountProof.verifyCurrentPasswordProof(userId, currentPassword));
    }

    /** Stages a candidate phone after a password or contact identity proof. */
    public void requestChange(Long userId, String phone, AccountCredentialProof.CredentialProof verifiedProof) {
        transactions.executeWithoutResult(status -> {
            User current = lockUser(userId);
            if (!matches(current, verifiedProof)) throw outdated();
            requireAvailable(userId, phone);
        });
        var provider = verification.startPhoneOwnershipChallenge(phone);
        String session = provider == null ? null : provider.getSession();
        long providerExpiry = provider == null ? 0 : provider.getExpireSeconds();
        if (session == null || session.isBlank() || session.length() > 2048 || providerExpiry <= 0) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "手机验证码服务暂不可用");
        }
        transactions.executeWithoutResult(status -> {
            User current = lockUser(userId);
            if (!matches(current, verifiedProof)) throw outdated();
            requireAvailable(userId, phone);
            changes.save(new AccountPhoneChange(userId, UUID.randomUUID().toString(),
                    accountProof.contactStamp(phone), accountProof.credentialStamp(current), session,
                    Instant.now().getEpochSecond() + Math.min(providerExpiry, 600), 5));
        });
    }

    public void confirmChange(Long userId, String phone, String code) {
        Attempt attempt = transactions.execute(status -> {
            User account = lockUser(userId);
            AccountPhoneChange challenge = changes.findById(userId).orElse(null);
            if (!validFor(challenge, account, phone) || challenge.remainingAttempts <= 0) return null;
            challenge.remainingAttempts--;
            return new Attempt(challenge.operationId, challenge.providerSession);
        });
        if (attempt == null) throw outdated();

        try {
            verification.verifyPhoneOwnership(phone, code, attempt.providerSession());
        } catch (ResponseStatusException providerError) {
            if (providerError.getStatusCode().value() == 401) throw outdated();
            throw providerError;
        }

        try {
            transactions.executeWithoutResult(status -> {
                User account = lockUser(userId);
                AccountPhoneChange challenge = changes.findById(userId).orElse(null);
                if (!validFor(challenge, account, phone) || !attempt.operationId().equals(challenge.operationId)) {
                    throw outdated();
                }
                requireAvailable(userId, phone);
                account.setPhone(phone);
                account.setPhoneVerified(true);
                account.rotateAuthVersion();
                changes.delete(challenge);
            });
        } catch (DataIntegrityViolationException conflict) {
            throw occupied();
        }
    }

    @Scheduled(fixedDelay = 3_600_000, initialDelay = 3_600_000)
    void clearExpiredChallenges() {
        transactions.executeWithoutResult(status -> changes.deleteExpired(Instant.now().getEpochSecond()));
    }

    private User lockUser(Long userId) {
        return users.findByIdForAccountUpdate(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    private boolean validFor(AccountPhoneChange challenge, User account, String phone) {
        return challenge != null && challenge.expiresAt > Instant.now().getEpochSecond()
                && challenge.contactStamp.equals(accountProof.contactStamp(phone))
                && challenge.credentialStamp.equals(accountProof.credentialStamp(account));
    }

    private boolean matches(User account, AccountCredentialProof.CredentialProof proof) {
        return account.getAuthVersion() == proof.authVersion()
                && proof.credentialStamp().equals(accountProof.credentialStamp(account));
    }

    private void requireAvailable(Long owner, String phone) {
        if (users.findByPhone(phone).filter(account -> !account.getId().equals(owner)).isPresent()) throw occupied();
    }

    private static ResponseStatusException outdated() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "验证码无效或已过期，请重新获取");
    }

    private static ResponseStatusException occupied() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "该手机号已被占用");
    }

    private record Attempt(String operationId, String providerSession) {}
}
