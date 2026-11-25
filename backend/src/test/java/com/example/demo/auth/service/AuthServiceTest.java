package com.example.demo.auth.service;

import com.example.demo.auth.JwtTokenProvider;
import com.example.demo.auth.dto.LoginRequest;
import com.example.demo.auth.dto.LoginResponse;
import com.example.demo.auth.service.otp.AuthVerifyService;
import com.example.demo.user.entity.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private LocalPasswordAuthenticator passwordAuthenticator;

    @Mock
    private JwtTokenProvider jwtTokenProvider;

    @Mock
    private AuthVerifyService authVerifyService;

    @Test
    void password_login_signs_the_authenticated_user_version() {
        User user = new User();
        user.setId(42L);
        user.setUsername("alice");
        user.rotateAuthVersion();
        user.rotateAuthVersion();

        LoginRequest request = new LoginRequest();
        request.setEmail("alice@example.com");
        request.setPassword("correct-password");
        when(passwordAuthenticator.authenticate("alice@example.com", null, "correct-password"))
                .thenReturn(user);
        when(jwtTokenProvider.generateToken(42L, "alice", 2L)).thenReturn("access-token");

        LoginResponse response = new AuthService(passwordAuthenticator, jwtTokenProvider, authVerifyService)
                .login(request);

        verify(jwtTokenProvider).generateToken(42L, "alice", 2L);
        assertThat(response.getAccessToken()).isEqualTo("access-token");
        assertThat(response.getUser().getId()).isEqualTo(42L);
    }
}
