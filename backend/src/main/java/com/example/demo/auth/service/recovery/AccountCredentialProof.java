package com.example.demo.auth.service.recovery;

import com.example.demo.user.entity.User;
import com.example.demo.user.repo.UserRepository;
import com.example.demo.user.service.PasswordPolicy;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class AccountCredentialProof {
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final SecretKeySpec key;

    AccountCredentialProof(UserRepository users, PasswordEncoder passwords,
            @Value("${app.security.jwt.secret:}") String secret) {
        this.users = users;
        this.passwords = passwords;
        this.key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    User requirePassword(Long userId, String currentPassword) {
        PasswordPolicy.requireBcryptLength(currentPassword);
        User user = users.findById(userId).filter(account -> !account.isClosed())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (!passwords.matches(currentPassword, user.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "当前密码不正确");
        }
        return user;
    }

    public long verifyCurrentPassword(Long userId, String currentPassword) {
        return requirePassword(userId, currentPassword).getAuthVersion();
    }

    public CredentialProof verifyCurrentPasswordProof(Long userId, String currentPassword) {
        User user = requirePassword(userId, currentPassword);
        return new CredentialProof(user.getAuthVersion(), credentialStamp(user));
    }

    public void requireUnchangedCredentials(Long userId, long version) {
        if (users.findAuthVersionById(userId).filter(current -> current == version).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "账号验证已失效，请重新登录");
        }
    }

    String codeMac(String challengeId, String contactStamp, String credentialStamp, String code) {
        return sign("account-recovery-v1\n" + challengeId + "\n" + contactStamp + "\n" + credentialStamp + "\n" + code);
    }

    String contactStamp(String address) {
        return sign("recovery-contact-v1\n" + address);
    }

    String credentialStamp(User user) {
        return sign("recovery-credential-v1\n" + user.getAuthVersion() + "\n" + user.getPasswordHash());
    }

    private String sign(String message) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            return HexFormat.of().formatHex(mac.doFinal(message.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException failure) {
            throw new IllegalStateException("无法生成恢复凭证", failure);
        }
    }

    public record CredentialProof(long authVersion, String credentialStamp) {}
}
