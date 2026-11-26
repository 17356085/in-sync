package com.example.demo.user.controller;

import com.example.demo.auth.service.recovery.AccountCredentialProof;
import com.example.demo.auth.service.recovery.EmailRecoveryService;
import com.example.demo.auth.service.recovery.SmsRecoveryService;
import com.example.demo.common.DistributedRateLimiter;
import com.example.demo.user.service.CoreAccountClosure;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/users/me/account-closure")
public class AccountClosureController extends AbstractUserControllerSupport {
    private final CoreAccountClosure closure;
    private final AccountCredentialProof accountProof;
    private final EmailRecoveryService emailRecovery;
    private final SmsRecoveryService smsRecovery;
    private final DistributedRateLimiter rateLimiter;

    public AccountClosureController(CoreAccountClosure closure, AccountCredentialProof accountProof,
            EmailRecoveryService emailRecovery, SmsRecoveryService smsRecovery, DistributedRateLimiter rateLimiter) {
        this.closure = closure;
        this.accountProof = accountProof;
        this.emailRecovery = emailRecovery;
        this.smsRecovery = smsRecovery;
        this.rateLimiter = rateLimiter;
    }

    @PostMapping("/email-code")
    public ResponseEntity<Void> requestCode() {
        Long owner = getUserId();
        rateLimiter.enforce("account-closure-email", owner.toString(), 600, 3);
        emailRecovery.requestClosureVerification(owner);
        return accepted();
    }

    @PostMapping("/phone-code")
    public ResponseEntity<Void> requestPhoneCode() {
        Long owner = getUserId();
        rateLimiter.enforce("account-closure-phone", owner.toString(), 600, 3);
        smsRecovery.requestClosureVerification(owner);
        return accepted();
    }

    @PostMapping
    public ResponseEntity<Void> submit(@Valid @RequestBody Confirmation request) {
        Long owner = getUserId();
        rateLimiter.enforce("account-closure", owner.toString(), 600, 10);
        if (!"注销账号".equals(request.confirmation())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请输入注销账号以确认");
        }
        boolean password = request.currentPassword() != null && !request.currentPassword().isEmpty();
        boolean email = request.emailCode() != null;
        boolean phone = request.phoneCode() != null;
        if ((password ? 1 : 0) + (email ? 1 : 0) + (phone ? 1 : 0) != 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请选择一种身份验证方式");
        }
        long version;
        if (password) {
            version = accountProof.verifyCurrentPassword(owner, request.currentPassword());
        } else if (email) {
            version = emailRecovery.verifyClosureCode(owner, request.emailCode());
        } else {
            version = smsRecovery.verifyClosureCode(owner, request.phoneCode());
        }
        closure.close(owner, version);
        return accepted();
    }

    private static ResponseEntity<Void> accepted() {
        return ResponseEntity.accepted().cacheControl(CacheControl.noStore().cachePrivate()).build();
    }

    public record Confirmation(@NotBlank @Size(max = 8) String confirmation, @Size(max = 72) String currentPassword,
            @Pattern(regexp = "[0-9]{8}") String emailCode,
            @Pattern(regexp = "[0-9]{4,10}") String phoneCode) {}
}
