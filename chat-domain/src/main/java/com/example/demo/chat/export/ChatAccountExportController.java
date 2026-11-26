package com.example.demo.chat.export;

import com.example.demo.chat.export.ChatAccountExport.Snapshot;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

/** Private HTTP entry point for the chat section of the account export. */
@RestController
@ConditionalOnProperty(name = "app.chat.owner", havingValue = "local", matchIfMissing = true)
@RequestMapping("/api/v1/chat")
public class ChatAccountExportController {
    private final ChatAccountExport export;

    public ChatAccountExportController(ChatAccountExport export) {
        this.export = export;
    }

    @ModelAttribute
    public void privateResponse(HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "private, no-store");
    }

    @GetMapping("/account-export")
    public ResponseEntity<Snapshot> export(@AuthenticationPrincipal Long user) {
        if (user == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "请先登录");
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore().cachePrivate()).body(export.read(user));
    }
}
