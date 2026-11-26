package com.example.demo.auth.controller;

import com.example.demo.auth.JwtTokenProvider.AuthenticatedSession;
import com.example.demo.auth.JwtTokenProvider.Session;
import com.example.demo.auth.session.AuthSession;
import com.example.demo.auth.session.AuthSessionService;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SecuritySessionsControllerTest {
    private final AuthSessionService sessions = mock(AuthSessionService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new SecuritySessionsController(sessions)).build();

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void list_returns_bounded_contract_and_marks_old_auth_version_as_revoked() throws Exception {
        authenticate(42L, "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA");
        Instant created = Instant.now().minusSeconds(30);
        AuthSession old = new AuthSession("BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB", 42L, 1L,
                created, created.plusSeconds(600), "Chrome on Windows");
        when(sessions.isTracked(42L, "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA")).thenReturn(true);
        when(sessions.currentAuthVersion(42L)).thenReturn(2L);
        when(sessions.listLatest(42L)).thenReturn(List.of(old));

        mvc.perform(get("/api/v1/users/me/security/sessions").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.currentTracked").value(true))
                .andExpect(jsonPath("$.sessions[0].id").value(old.getId()))
                .andExpect(jsonPath("$.sessions[0].device").value("Chrome on Windows"))
                .andExpect(jsonPath("$.sessions[0].status").value("revoked"))
                .andExpect(jsonPath("$.sessions[0].current").value(false));
    }

    @Test
    void revoke_is_owner_scoped_and_current_legacy_token_is_a_noop() throws Exception {
        String id = "BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB";
        authenticate(42L, null);
        when(sessions.revoke(42L, id)).thenReturn(false);
        mvc.perform(delete("/api/v1/users/me/security/sessions/{id}", id))
                .andExpect(status().isNotFound());

        mvc.perform(delete("/api/v1/users/me/security/sessions/current"))
                .andExpect(status().isNoContent());
        verify(sessions, org.mockito.Mockito.never()).revoke(42L, null);
    }

    private void authenticate(long userId, String sid) {
        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(userId, null, List.of());
        authentication.setDetails(new AuthenticatedSession(
                new Session(userId, Instant.now().plusSeconds(600).getEpochSecond()), sid));
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }
}
