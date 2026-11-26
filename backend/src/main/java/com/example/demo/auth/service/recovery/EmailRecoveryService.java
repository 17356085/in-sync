package com.example.demo.auth.service.recovery;

import com.example.demo.user.entity.User;
import com.example.demo.user.repo.UserRepository;
import com.example.demo.user.service.PasswordPolicy;
import jakarta.annotation.PreDestroy;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
public class EmailRecoveryService {
    private static final Logger LOG = LoggerFactory.getLogger(EmailRecoveryService.class);
    private static final int EXPIRY_SECONDS = 600;
    private static final int ATTEMPTS = 5;
    private static final String INVALID_CODE = "验证码无效或已过期，请重新获取";

    private final UserRepository users;
    private final AccountEmailChallengeRepository challenges;
    private final PasswordEncoder passwords;
    private final SmtpRecoveryMailer mailer;
    private final TransactionTemplate transactions;
    private final AccountCredentialProof proof;
    private final SecureRandom random = new SecureRandom();
    private final ThreadPoolExecutor mailTasks = new ThreadPoolExecutor(
            2, 2, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(64),
            task -> new Thread(task, "account-recovery-mail"));

    public EmailRecoveryService(UserRepository users, AccountEmailChallengeRepository challenges,
            PasswordEncoder passwords, SmtpRecoveryMailer mailer, AccountCredentialProof proof,
            PlatformTransactionManager transactionManager) {
        this.users = users;
        this.challenges = challenges;
        this.passwords = passwords;
        this.mailer = mailer;
        this.transactions = new TransactionTemplate(transactionManager);
        this.proof = proof;
    }

    public void requestReset(String normalizedEmail) {
        requireMail();
        submitMail(() -> {
            List<Long> matches = users.findIdsByNormalizedEmail(normalizedEmail);
            if (matches.size() != 1) return;
            Delivery delivery = transactions.execute(status -> users.findByIdForAccountUpdate(matches.getFirst())
                    .filter(user -> user.isEmailVerified()
                            && normalizeEmail(user.getEmail()).equals(normalizedEmail))
                    .map(user -> issue(user, Purpose.RESET)).orElse(null));
            deliver(delivery, Purpose.RESET);
        });
    }

    public void resetPassword(String normalizedEmail, String code, String newPassword) {
        PasswordPolicy.requireNewPassword(newPassword);
        if (!Boolean.TRUE.equals(transactions.execute(status -> {
            List<Long> matches = users.findIdsByNormalizedEmail(normalizedEmail);
            if (matches.size() != 1) return false;
            User user = users.findByIdForAccountUpdate(matches.getFirst()).orElse(null);
            if (user == null || !user.isEmailVerified() || !normalizeEmail(user.getEmail()).equals(normalizedEmail)
                    || !consume(user, Purpose.RESET, code)) return false;
            user.setPasswordHash(passwords.encode(newPassword));
            user.rotateAuthVersion();
            return true;
        }))) throw invalidCode();
    }

    public EmailStatus emailStatus(Long userId) {
        User user = requireUser(userId);
        return new EmailStatus(user.getEmail(), user.isEmailVerified());
    }

    public void requestVerification(Long userId, String currentPassword) {
        requireMail();
        User account = proof.requirePassword(userId, currentPassword);
        if (account.getEmail() == null || account.getEmail().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请先在账户设置中保存邮箱");
        }
        if (account.isEmailVerified()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "邮箱已验证");
        }
        String authorizedEmail = account.getEmail();
        String authorizedCredential = proof.credentialStamp(account);
        submitMail(() -> {
            Delivery delivery = transactions.execute(status -> users.findByIdForAccountUpdate(userId)
                    .filter(user -> !user.isEmailVerified() && Objects.equals(authorizedEmail, user.getEmail())
                            && authorizedCredential.equals(proof.credentialStamp(user)))
                    .map(user -> issue(user, Purpose.VERIFY)).orElse(null));
            deliver(delivery, Purpose.VERIFY);
        });
    }

    public void verifyEmail(Long userId, String code) {
        if (!Boolean.TRUE.equals(transactions.execute(status -> {
            User user = users.findByIdForAccountUpdate(userId).orElse(null);
            if (user == null || user.isEmailVerified() || !consume(user, Purpose.VERIFY, code)) return false;
            user.setEmailVerified(true);
            return true;
        }))) throw invalidCode();
    }

    public void requestExportVerification(Long userId) {
        requestSensitiveVerification(userId, Purpose.EXPORT);
    }

    public void requestClosureVerification(Long userId) {
        requestSensitiveVerification(userId, Purpose.CLOSE);
    }

    private void requestSensitiveVerification(Long userId, Purpose purpose) {
        requireMail();
        User account = requireUser(userId);
        if (!account.isEmailVerified() || normalizeEmail(account.getEmail()).isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请使用当前密码，或先验证找回邮箱");
        }
        String authorizedEmail = account.getEmail();
        String authorizedCredential = proof.credentialStamp(account);
        submitMail(() -> {
            Delivery delivery = transactions.execute(status -> users.findByIdForAccountUpdate(userId)
                    .filter(user -> user.isEmailVerified() && Objects.equals(authorizedEmail, user.getEmail())
                            && authorizedCredential.equals(proof.credentialStamp(user)))
                    .map(user -> issue(user, purpose)).orElse(null));
            deliver(delivery, purpose);
        });
    }

    public long verifyExportCode(Long userId, String code) {
        return verifySensitiveCode(userId, Purpose.EXPORT, code);
    }

    public long verifyClosureCode(Long userId, String code) {
        return verifySensitiveCode(userId, Purpose.CLOSE, code);
    }

    /** Sends an identity proof to the account's already verified email before a contact rebind. */
    public void requestContactIdentity(Long userId, String target) {
        requestSensitiveVerification(userId, contactPurpose(target));
    }

    /** Consumes the target-scoped identity proof and returns the credential proof it established. */
    public AccountCredentialProof.CredentialProof verifyContactIdentityCode(Long userId, String target, String code) {
        return verifySensitiveProof(userId, contactPurpose(target), code);
    }

    private long verifySensitiveCode(Long userId, Purpose purpose, String code) {
        return verifySensitiveProof(userId, purpose, code).authVersion();
    }

    private AccountCredentialProof.CredentialProof verifySensitiveProof(Long userId, Purpose purpose, String code) {
        AccountCredentialProof.CredentialProof credential = transactions.execute(status -> users.findByIdForAccountUpdate(userId)
                .filter(user -> user.isEmailVerified() && consume(user, purpose, code))
                .map(user -> new AccountCredentialProof.CredentialProof(user.getAuthVersion(),
                        proof.credentialStamp(user))).orElse(null));
        if (credential == null) throw invalidCode();
        return credential;
    }

    public void requestEmailChange(Long userId, String candidate, String currentPassword) {
        requestEmailChange(userId, candidate, proof.verifyCurrentPasswordProof(userId, currentPassword));
    }

    /** Stages a candidate email after a password or contact identity proof. */
    public void requestEmailChange(Long userId, String candidate, AccountCredentialProof.CredentialProof verifiedProof) {
        requireMail();
        requireAvailableEmail(userId, candidate);
        submitMail(() -> {
            Delivery delivery = transactions.execute(status -> users.findByIdForAccountUpdate(userId)
                    .filter(user -> user.getAuthVersion() == verifiedProof.authVersion()
                            && verifiedProof.credentialStamp().equals(proof.credentialStamp(user)))
                    .map(user -> issue(user, Purpose.REPLACE_EMAIL, candidate)).orElse(null));
            deliver(delivery, Purpose.REPLACE_EMAIL);
        });
    }

    public void replaceEmail(Long userId, String candidate, String code) {
        try {
            if (!Boolean.TRUE.equals(transactions.execute(status -> {
                User user = users.findByIdForAccountUpdate(userId).orElse(null);
                if (user == null || !consume(user, Purpose.REPLACE_EMAIL, candidate, code)) return false;
                requireAvailableEmail(userId, candidate);
                user.setEmail(candidate);
                user.setEmailVerified(true);
                user.rotateAuthVersion();
                return true;
            }))) throw invalidCode();
        } catch (DataIntegrityViolationException conflict) {
            throw unavailableAddress();
        }
    }

    private void requireAvailableEmail(Long userId, String candidate) {
        if (users.findIdsByNormalizedEmail(candidate).stream().anyMatch(id -> !id.equals(userId))) {
            throw unavailableAddress();
        }
    }

    private static ResponseStatusException unavailableAddress() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "该邮箱已被使用");
    }

    private Delivery issue(User user, Purpose purpose) {
        return issue(user, purpose, user.getEmail());
    }

    private Delivery issue(User user, Purpose purpose, String email) {
        String key = challengeId(user, purpose);
        String contact = proof.contactStamp(email);
        String stamp = proof.credentialStamp(user);
        String code = String.format(Locale.ROOT, "%08d", random.nextInt(100_000_000));
        challenges.save(new AccountEmailChallenge(key, contact, stamp, proof.codeMac(key, contact, stamp, code),
                Instant.now().getEpochSecond() + EXPIRY_SECONDS, ATTEMPTS));
        return new Delivery(email, code);
    }

    /** The account row is locked by the caller across every challenge mutation. */
    private boolean consume(User user, Purpose purpose, String code) {
        return consume(user, purpose, user.getEmail(), code);
    }

    private boolean consume(User user, Purpose purpose, String email, String code) {
        AccountEmailChallenge challenge = challenges.findById(challengeId(user, purpose)).orElse(null);
        if (challenge == null) return false;
        if (challenge.expiresAt <= Instant.now().getEpochSecond()
                || challenge.remainingAttempts <= 0
                || !challenge.credentialStamp.equals(proof.credentialStamp(user))) {
            challenges.delete(challenge);
            return false;
        }
        if (!challenge.contactStamp.equals(proof.contactStamp(email))) return false;
        String computed = proof.codeMac(challenge.key, challenge.contactStamp, challenge.credentialStamp, code);
        if (!MessageDigest.isEqual(challenge.codeMac.getBytes(StandardCharsets.US_ASCII),
                computed.getBytes(StandardCharsets.US_ASCII))) {
            if (--challenge.remainingAttempts <= 0) challenges.delete(challenge);
            return false;
        }
        challenges.delete(challenge);
        return true;
    }

    private User requireUser(Long userId) {
        return users.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    private void requireMail() {
        if (!mailer.isConfigured()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "邮箱验证服务暂不可用");
        }
    }

    private void submitMail(Runnable task) {
        // Queue the same work for any syntactically valid reset address. Account lookups and SMTP
        // run away from the public request thread, with a bounded queue to absorb short bursts.
        try {
            mailTasks.execute(() -> {
                try {
                    task.run();
                } catch (RuntimeException failure) {
                    LOG.warn("Account recovery delivery failed ({})", failure.getClass().getSimpleName());
                }
            });
        } catch (RejectedExecutionException failure) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "邮箱验证服务繁忙，请稍后再试");
        }
    }

    private void deliver(Delivery delivery, Purpose purpose) {
        if (delivery == null) return;
        if (purpose == Purpose.REPLACE_EMAIL) {
            mailer.sendContactChangeCode(delivery.email(), delivery.code());
        } else if (purpose == Purpose.CHANGE_EMAIL || purpose == Purpose.CHANGE_PHONE) {
            mailer.sendContactIdentityCode(delivery.email(), delivery.code(),
                    purpose == Purpose.CHANGE_EMAIL ? "email" : "phone");
        } else if (purpose == Purpose.EXPORT) {
            mailer.sendExportCode(delivery.email(), delivery.code());
        } else if (purpose == Purpose.CLOSE) {
            mailer.sendClosureCode(delivery.email(), delivery.code());
        } else {
            mailer.sendCode(delivery.email(), delivery.code(), purpose == Purpose.RESET);
        }
    }

    @PreDestroy
    void stopMailTasks() {
        mailTasks.shutdownNow();
    }

    private static ResponseStatusException invalidCode() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, INVALID_CODE);
    }

    private static String challengeId(User user, Purpose purpose) {
        return purpose.name() + ":" + user.getId();
    }

    private static String normalizeEmail(String email) {
        return email == null ? "" : email.toLowerCase(Locale.ROOT);
    }

    private static Purpose contactPurpose(String target) {
        return switch (target == null ? "" : target.trim().toLowerCase(Locale.ROOT)) {
            case "email" -> Purpose.CHANGE_EMAIL;
            case "phone" -> Purpose.CHANGE_PHONE;
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "联系方式目标无效");
        };
    }

    private enum Purpose { RESET, VERIFY, REPLACE_EMAIL, CHANGE_EMAIL, CHANGE_PHONE, EXPORT, CLOSE }

    private record Delivery(String email, String code) {}

    public record EmailStatus(String email, boolean verified) {}
}
