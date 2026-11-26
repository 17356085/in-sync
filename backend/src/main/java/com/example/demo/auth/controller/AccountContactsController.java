package com.example.demo.auth.controller;

import com.example.demo.auth.service.recovery.EmailRecoveryService;
import com.example.demo.auth.service.recovery.PhoneContactService;
import com.example.demo.common.DistributedRateLimiter;
import com.example.demo.common.RequestIdentity;
import com.example.demo.user.repo.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Locale;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/users/me/security/contacts")
public class AccountContactsController {
    private final UserRepository users;
    private final EmailRecoveryService email;
    private final PhoneContactService phone;
    private final DistributedRateLimiter limits;

    public AccountContactsController(UserRepository users, EmailRecoveryService email, PhoneContactService phone,
            DistributedRateLimiter limits) {
        this.users = users;
        this.email = email;
        this.phone = phone;
        this.limits = limits;
    }

    @GetMapping
    public ResponseEntity<Contacts> contacts(@AuthenticationPrincipal Long userId) {
        var user = users.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new Contacts(user.getEmail(), user.isEmailVerified(), user.getPhone(), user.isPhoneVerified()));
    }

    @PostMapping("/email/request")
    public ResponseEntity<Void> requestEmail(@AuthenticationPrincipal Long userId,
            @Valid @RequestBody EmailRequest request, HttpServletRequest http) {
        String value = normalize(request.value());
        limitRequest("email", userId, value, http);
        email.requestEmailChange(userId, value, request.currentPassword());
        return ResponseEntity.accepted().cacheControl(CacheControl.noStore()).build();
    }

    @PostMapping("/email/confirm")
    public ResponseEntity<Void> confirmEmail(@AuthenticationPrincipal Long userId,
            @Valid @RequestBody EmailConfirmation request) {
        limitConfirmation("email", userId);
        email.replaceEmail(userId, normalize(request.value()), request.code());
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @PostMapping("/phone/request")
    public ResponseEntity<Void> requestPhone(@AuthenticationPrincipal Long userId,
            @Valid @RequestBody PhoneRequest request, HttpServletRequest http) {
        limitRequest("phone", userId, request.value(), http);
        phone.requestChange(userId, request.value(), request.currentPassword());
        return ResponseEntity.accepted().cacheControl(CacheControl.noStore()).build();
    }

    @PostMapping("/phone/confirm")
    public ResponseEntity<Void> confirmPhone(@AuthenticationPrincipal Long userId,
            @Valid @RequestBody PhoneConfirmation request) {
        limitConfirmation("phone", userId);
        phone.confirmChange(userId, request.value(), request.code());
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    private void limitRequest(String channel, Long userId, String destination, HttpServletRequest http) {
        limits.enforce("contact-" + channel + "-request-ip", RequestIdentity.clientIp(http), 300, 15);
        limits.enforce("contact-" + channel + "-request-user", userId.toString(), 60, 1);
        limits.enforce("contact-" + channel + "-request-destination", destination, 300, 3);
    }

    private void limitConfirmation(String channel, Long userId) {
        limits.enforce("contact-" + channel + "-confirm-user", userId.toString(), 600, 10);
    }

    private static String normalize(String email) {
        return email.toLowerCase(Locale.ROOT);
    }

    public record Contacts(String email, boolean emailVerified, String phone, boolean phoneVerified) {}

    public record EmailRequest(@NotBlank @Email @Size(max = 255) String value,
            @NotBlank @Size(max = 72) String currentPassword) {}

    public record EmailConfirmation(@NotBlank @Email @Size(max = 255) String value,
            @NotBlank @Pattern(regexp = "[0-9]{8}") String code) {}

    public record PhoneRequest(@NotBlank @Pattern(regexp = "1[0-9]{10}") String value,
            @NotBlank @Size(max = 72) String currentPassword) {}

    public record PhoneConfirmation(@NotBlank @Pattern(regexp = "1[0-9]{10}") String value,
            @NotBlank @Pattern(regexp = "[0-9]{4,10}") String code) {}
}
