package com.example.demo.auth.controller;

import com.example.demo.auth.service.recovery.EmailRecoveryService;
import com.example.demo.auth.service.recovery.EmailRecoveryService.EmailStatus;
import com.example.demo.common.DistributedRateLimiter;
import com.example.demo.common.RequestIdentity;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Locale;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AccountRecoveryController {
    private final EmailRecoveryService recovery;
    private final DistributedRateLimiter rateLimiter;

    public AccountRecoveryController(EmailRecoveryService recovery, DistributedRateLimiter rateLimiter) {
        this.recovery = recovery;
        this.rateLimiter = rateLimiter;
    }

    @PostMapping("/api/v1/auth/password-reset/request")
    public ResponseEntity<Void> requestReset(@Valid @RequestBody ResetRequest request, HttpServletRequest http) {
        String email = normalizeEmail(request.email());
        rateLimiter.enforce("reset-request-ip", RequestIdentity.clientIp(http), 300, 20);
        rateLimiter.enforce("reset-request-email", email, 60, 1);
        recovery.requestReset(email);
        return ResponseEntity.accepted().cacheControl(CacheControl.noStore()).build();
    }

    @PostMapping("/api/v1/auth/password-reset/confirm")
    public ResponseEntity<Void> confirmReset(@Valid @RequestBody ResetConfirmation request, HttpServletRequest http) {
        String email = normalizeEmail(request.email());
        rateLimiter.enforce("reset-confirm-ip", RequestIdentity.clientIp(http), 300, 30);
        rateLimiter.enforce("reset-confirm-email", email, 600, 10);
        recovery.resetPassword(email, request.code(), request.newPassword());
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @GetMapping("/api/v1/users/me/recovery-email")
    public ResponseEntity<EmailStatus> emailStatus(@AuthenticationPrincipal Long userId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(recovery.emailStatus(userId));
    }

    @PostMapping("/api/v1/users/me/recovery-email/request")
    public ResponseEntity<Void> requestVerification(
            @AuthenticationPrincipal Long userId, @Valid @RequestBody VerificationRequest request) {
        rateLimiter.enforce("recovery-email-request-user", userId.toString(), 60, 1);
        recovery.requestVerification(userId, request.currentPassword());
        return ResponseEntity.accepted().cacheControl(CacheControl.noStore()).build();
    }

    @PostMapping("/api/v1/users/me/recovery-email/confirm")
    public ResponseEntity<Void> confirmVerification(
            @AuthenticationPrincipal Long userId, @Valid @RequestBody VerificationConfirmation request) {
        rateLimiter.enforce("recovery-email-confirm-user", userId.toString(), 600, 10);
        recovery.verifyEmail(userId, request.code());
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    private static String normalizeEmail(String email) {
        return email.toLowerCase(Locale.ROOT);
    }

    public record ResetRequest(@NotBlank @Email @Size(max = 255) String email) {}

    public record ResetConfirmation(
            @NotBlank @Email @Size(max = 255) String email,
            @Pattern(regexp = "[0-9]{8}") @NotBlank String code,
            @NotBlank @Size(max = 72) String newPassword) {}

    public record VerificationRequest(@NotBlank @Size(max = 72) String currentPassword) {}

    public record VerificationConfirmation(@Pattern(regexp = "[0-9]{8}") @NotBlank String code) {}
}
