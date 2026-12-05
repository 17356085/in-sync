package com.example.demo.chat.controller;

import com.example.demo.auth.JwtTokenProvider.AuthenticatedSession;
import com.example.demo.auth.JwtTokenProvider.Session;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class ChatRealtimeSessionController {
    @GetMapping({"/api/v1/chat/realtime/session", "/api/v1/auth/session"})
    public ResponseEntity<Session> session() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        Session session = authentication != null && authentication.getDetails() instanceof AuthenticatedSession details
                ? details.session()
                : null;
        if (session == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore().cachePrivate()).body(session);
    }
}
