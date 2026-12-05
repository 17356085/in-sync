package com.example.chatprocess.lifecycle;

import com.example.demo.chat.lifecycle.ChatAccountClosure;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Private Core-to-chat receiver for account closure cleanup. */
@RestController
@RequestMapping("/internal/v1/chat")
public class ChatAccountClosureController {
    private final ChatAccountClosure closure;

    public ChatAccountClosureController(ChatAccountClosure closure) {
        this.closure = closure;
    }

    @ModelAttribute
    public void noStore(HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
    }

    @PostMapping("/account-closure")
    public ResponseEntity<Void> close(@Valid @RequestBody AccountClosureRequest request) {
        closure.close(request.userId());
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    public record AccountClosureRequest(@Positive long userId) {}
}
