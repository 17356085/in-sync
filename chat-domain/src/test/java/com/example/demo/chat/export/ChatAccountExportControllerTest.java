package com.example.demo.chat.export;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.example.demo.common.GlobalExceptionHandler;

class ChatAccountExportControllerTest {
    private ChatAccountExport export;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        export = mock(ChatAccountExport.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new ChatAccountExportController(export))
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void requires_current_authentication_and_does_not_accept_an_owner_parameter() throws Exception {
        mockMvc.perform(get("/api/v1/chat/account-export").param("userId", "99"))
                .andExpect(status().isUnauthorized());
        verify(export, never()).read(99L);
    }

    @Test
    void reads_the_authenticated_owner_and_marks_response_private() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(authentication(7L));
        when(export.read(7L)).thenReturn(new ChatAccountExport.Snapshot(false, List.of(), List.of()));

        mockMvc.perform(get("/api/v1/chat/account-export").param("userId", "99"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.containsString("private"),
                        org.hamcrest.Matchers.containsString("no-store"))));

        verify(export).read(7L);
        verify(export, never()).read(99L);
    }

    private static TestingAuthenticationToken authentication(Long userId) {
        TestingAuthenticationToken authentication = new TestingAuthenticationToken(userId, null);
        authentication.setAuthenticated(true);
        return authentication;
    }
}
