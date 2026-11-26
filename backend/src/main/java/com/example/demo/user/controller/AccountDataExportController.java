package com.example.demo.user.controller;

import com.example.demo.auth.service.recovery.AccountCredentialProof;
import com.example.demo.auth.service.recovery.EmailRecoveryService;
import com.example.demo.auth.service.recovery.SmsRecoveryService;
import com.example.demo.common.DistributedRateLimiter;
import com.example.demo.user.export.CoreAccountDataExport;
import jakarta.validation.Valid;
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
@RequestMapping("/api/v1/users/me/data-export")
public class AccountDataExportController extends AbstractUserControllerSupport {
    private final CoreAccountDataExport export;
    private final AccountCredentialProof accountProof;
    private final EmailRecoveryService emailRecovery;
    private final SmsRecoveryService smsRecovery;
    private final DistributedRateLimiter rateLimiter;

    public AccountDataExportController(CoreAccountDataExport export, AccountCredentialProof accountProof,
            EmailRecoveryService emailRecovery, SmsRecoveryService smsRecovery, DistributedRateLimiter rateLimiter) {
        this.export = export;
        this.accountProof = accountProof;
        this.emailRecovery = emailRecovery;
        this.smsRecovery = smsRecovery;
        this.rateLimiter = rateLimiter;
    }

    @PostMapping("/email-code")
    public ResponseEntity<Void> requestCode() {
        Long owner = getUserId();
        rateLimiter.enforce("account-export-email", owner.toString(), 600, 3);
        emailRecovery.requestExportVerification(owner);
        return ResponseEntity.accepted().cacheControl(CacheControl.noStore().cachePrivate()).build();
    }

    @PostMapping("/phone-code")
    public ResponseEntity<Void> requestPhoneCode() {
        Long owner = getUserId();
        rateLimiter.enforce("account-export-phone", owner.toString(), 600, 3);
        smsRecovery.requestExportVerification(owner);
        return ResponseEntity.accepted().cacheControl(CacheControl.noStore().cachePrivate()).build();
    }

    @PostMapping
    public ResponseEntity<CoreAccountDataExport.Snapshot> downloadCore(@Valid @RequestBody Confirmation request) {
        Long owner = getUserId();
        rateLimiter.enforce("account-export", owner.toString(), 600, 10);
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
            version = emailRecovery.verifyExportCode(owner, request.emailCode());
        } else {
            version = smsRecovery.verifyExportCode(owner, request.phoneCode());
        }
        var snapshot = export.read(owner);
        accountProof.requireUnchangedCredentials(owner, version);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore().cachePrivate()).body(snapshot);
    }

    public record Confirmation(@Size(max = 72) String currentPassword,
            @Pattern(regexp = "[0-9]{8}") String emailCode,
            @Pattern(regexp = "[0-9]{4,10}") String phoneCode) {}
}
