package com.example.demo.auth.service.recovery;

import com.example.demo.user.entity.User;
import com.example.demo.user.repo.UserRepository;
import com.example.demo.user.service.PasswordPolicy;
import jakarta.annotation.PreDestroy;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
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
    private final SecretKeySpec challengeKey;
    private final SecureRandom random = new SecureRandom();
    private final ThreadPoolExecutor mailTasks = new ThreadPoolExecutor(
            2, 2, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(64),
            task -> new Thread(task, "account-recovery-mail"));

    public EmailRecoveryService(UserRepository users, AccountEmailChallengeRepository challenges,
            PasswordEncoder passwords, SmtpRecoveryMailer mailer, PlatformTransactionManager transactionManager,
            @Value("${app.security.jwt.secret:}") String secret) {
        this.users = users;
        this.challenges = challenges;
        this.passwords = passwords;
        this.mailer = mailer;
        this.transactions = new TransactionTemplate(transactionManager);
        // The purpose-specific prefix in each MAC separates it from a signed access token.
        this.challengeKey = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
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
        PasswordPolicy.requireBcryptLength(currentPassword);
        User account = requireUser(userId);
        if (!passwords.matches(currentPassword, account.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "当前密码不正确");
        }
        if (account.getEmail() == null || account.getEmail().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请先在账户设置中保存邮箱");
        }
        if (account.isEmailVerified()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "邮箱已验证");
        }
        String authorizedEmail = account.getEmail();
        String authorizedCredential = credentialStamp(account);
        submitMail(() -> {
            Delivery delivery = transactions.execute(status -> users.findByIdForAccountUpdate(userId)
                    .filter(user -> !user.isEmailVerified() && Objects.equals(authorizedEmail, user.getEmail())
                            && authorizedCredential.equals(credentialStamp(user)))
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

    private Delivery issue(User user, Purpose purpose) {
        String key = challengeId(user, purpose);
        String email = user.getEmail();
        String contact = contactStamp(email);
        String stamp = credentialStamp(user);
        String code = String.format(Locale.ROOT, "%08d", random.nextInt(100_000_000));
        challenges.save(new AccountEmailChallenge(key, contact, stamp, codeMac(key, contact, stamp, code),
                Instant.now().getEpochSecond() + EXPIRY_SECONDS, ATTEMPTS));
        return new Delivery(email, code);
    }

    /** The account row is locked by the caller across every challenge mutation. */
    private boolean consume(User user, Purpose purpose, String code) {
        AccountEmailChallenge challenge = challenges.findById(challengeId(user, purpose)).orElse(null);
        if (challenge == null) return false;
        if (challenge.expiresAt <= Instant.now().getEpochSecond()
                || challenge.remainingAttempts <= 0
                || !challenge.contactStamp.equals(contactStamp(user.getEmail()))
                || !challenge.credentialStamp.equals(credentialStamp(user))) {
            challenges.delete(challenge);
            return false;
        }
        String computed = codeMac(challenge.key, challenge.contactStamp, challenge.credentialStamp, code);
        if (!MessageDigest.isEqual(challenge.codeMac.getBytes(StandardCharsets.US_ASCII),
                computed.getBytes(StandardCharsets.US_ASCII))) {
            if (--challenge.remainingAttempts <= 0) challenges.delete(challenge);
            return false;
        }
        challenges.delete(challenge);
        return true;
    }

    private String codeMac(String key, String contact, String stamp, String code) {
        return mac("account-recovery-v1\n" + key + "\n" + contact + "\n" + stamp + "\n" + code);
    }

    private String contactStamp(String email) {
        return mac("recovery-contact-v1\n" + email);
    }

    private String credentialStamp(User user) {
        return mac("recovery-credential-v1\n" + user.getAuthVersion() + "\n" + user.getPasswordHash());
    }

    private String mac(String message) {
        try {
            Mac hmac = Mac.getInstance("HmacSHA256");
            hmac.init(challengeKey);
            return HexFormat.of().formatHex(hmac.doFinal(message.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException failure) {
            throw new IllegalStateException("无法生成恢复凭证", failure);
        }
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
        if (delivery != null) mailer.sendCode(delivery.email(), delivery.code(), purpose == Purpose.RESET);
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

    private enum Purpose { RESET, VERIFY }

    private record Delivery(String email, String code) {}

    public record EmailStatus(String email, boolean verified) {}
}
