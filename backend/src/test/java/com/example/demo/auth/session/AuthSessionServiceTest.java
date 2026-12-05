package com.example.demo.auth.session;

import com.example.demo.user.repo.UserRepository;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuthSessionServiceTest {
    @Test
    void labels_are_coarse_and_unknown_agents_do_not_persist_raw_user_agent() {
        assertThat(AuthSessionService.deviceLabel(
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/131.0 Safari/537.36"))
                .isEqualTo("Chrome on Windows");
        assertThat(AuthSessionService.deviceLabel((String) null)).isEqualTo(AuthSessionService.DEFAULT_DEVICE_LABEL);
    }

    @Test
    void registration_rejects_noncanonical_ids_and_revoke_is_owner_scoped() {
        AuthSessionRepository repository = mock(AuthSessionRepository.class);
        AuthSessionService service = new AuthSessionService(repository, mock(UserRepository.class));
        Instant created = Instant.now();
        Instant expires = created.plusSeconds(60);

        assertThatThrownBy(() -> service.register("not-a-sid", 42L, 0L, created, expires))
                .isInstanceOf(IllegalArgumentException.class);

        String id = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";
        when(repository.revokeIfOwned(any(), any(), any())).thenReturn(0);
        assertThat(service.revoke(99L, id)).isFalse();
        verify(repository).revokeIfOwned(eq(id), eq(99L), any(Instant.class));
    }

    @Test
    void current_auth_version_is_read_for_reset_history_status() {
        AuthSessionRepository repository = mock(AuthSessionRepository.class);
        UserRepository users = mock(UserRepository.class);
        when(users.findAuthVersionById(42L)).thenReturn(Optional.of(3L));

        assertThat(new AuthSessionService(repository, users).currentAuthVersion(42L)).isEqualTo(3L);
    }
}
