package com.example.demo.user.service;

import com.example.demo.auth.service.otp.AuthVerifyService;
import com.example.demo.user.dto.BasicInfoUpdateRequest;
import com.example.demo.user.dto.RegisterRequest;
import com.example.demo.user.entity.User;
import com.example.demo.user.repo.UserProfileRepository;
import com.example.demo.user.repo.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UserServicePhoneConflictTest {
    private static final String PHONE = "13800138000";

    private UserRepository userRepository;
    private PasswordEncoder passwordEncoder;
    private UserService service;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        UserProfileRepository userProfileRepository = mock(UserProfileRepository.class);
        passwordEncoder = mock(PasswordEncoder.class);
        AuthVerifyService authVerifyService = mock(AuthVerifyService.class);
        service = new UserService(userRepository, userProfileRepository, passwordEncoder, authVerifyService);
    }

    @Test
    void registration_with_existing_phone_returns_conflict() {
        RegisterRequest request = new RegisterRequest();
        request.setUsername("phone-conflict-user");
        request.setEmail("phone-conflict@example.test");
        request.setPhone(PHONE);
        request.setPassword("Password1");
        when(userRepository.existsByPhone(PHONE)).thenReturn(true);

        Throwable thrown = catchThrowable(() -> service.register(request));

        assertPhoneConflict(thrown);
        verify(userRepository, never()).save(org.mockito.ArgumentMatchers.any(User.class));
        verify(passwordEncoder, never()).encode(org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void basic_info_update_rejects_contact_change_before_phone_conflict_lookup() {
        User current = user(7L, "current-user", "current@example.test", "13800138001");
        current.setEmailVerified(true);
        current.setPhoneVerified(true);
        BasicInfoUpdateRequest request = new BasicInfoUpdateRequest();
        request.setPhone(PHONE);
        when(userRepository.findByIdForAccountUpdate(7L)).thenReturn(Optional.of(current));

        Throwable thrown = catchThrowable(() -> service.updateBasicInfo(7L, request));

        assertContactChangeRejected(thrown);
        assertThat(current.getPhone()).isEqualTo("13800138001");
        assertThat(current.isEmailVerified()).isTrue();
        assertThat(current.isPhoneVerified()).isTrue();
        verify(userRepository, never()).save(org.mockito.ArgumentMatchers.any(User.class));
        verify(userRepository, never()).findByPhone(org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void registration_explicitly_starts_with_both_contacts_unverified() {
        RegisterRequest request = new RegisterRequest();
        request.setUsername("new-contact-user");
        request.setEmail("new-contact@example.test");
        request.setPhone("13800138009");
        request.setPassword("Password1");
        when(passwordEncoder.encode("Password1")).thenReturn("encoded");
        when(userRepository.save(org.mockito.ArgumentMatchers.any(User.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.register(request);

        var captured = org.mockito.ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captured.capture());
        assertThat(captured.getValue().isEmailVerified()).isFalse();
        assertThat(captured.getValue().isPhoneVerified()).isFalse();
    }

    @Test
    void basic_info_update_preserves_contacts_and_verification_for_profile_change() {
        User current = user(7L, "current-user", "current@example.test", PHONE);
        current.setEmailVerified(true);
        current.setPhoneVerified(true);
        BasicInfoUpdateRequest request = new BasicInfoUpdateRequest();
        request.setUsername("renamed_user");
        when(userRepository.findByIdForAccountUpdate(7L)).thenReturn(Optional.of(current));
        when(userRepository.save(org.mockito.ArgumentMatchers.any(User.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        var updated = service.updateBasicInfo(7L, request);

        assertThat(updated.getUsername()).isEqualTo("renamed_user");
        assertThat(current.getEmail()).isEqualTo("current@example.test");
        assertThat(current.getPhone()).isEqualTo(PHONE);
        assertThat(current.isEmailVerified()).isTrue();
        assertThat(current.isPhoneVerified()).isTrue();
    }

    @Test
    void basic_info_update_with_same_contacts_preserves_both_verification_flags() {
        User current = user(7L, "current-user", "current@example.test", PHONE);
        current.setEmailVerified(true);
        current.setPhoneVerified(true);
        BasicInfoUpdateRequest request = new BasicInfoUpdateRequest();
        request.setEmail(current.getEmail());
        request.setPhone(current.getPhone());
        when(userRepository.findByIdForAccountUpdate(7L)).thenReturn(Optional.of(current));
        when(userRepository.findByUsername(current.getUsername())).thenReturn(Optional.of(current));
        when(userRepository.findByEmail(current.getEmail())).thenReturn(Optional.of(current));
        when(userRepository.findByPhone(current.getPhone())).thenReturn(Optional.of(current));
        when(userRepository.save(org.mockito.ArgumentMatchers.any(User.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.updateBasicInfo(7L, request);

        assertThat(current.isEmailVerified()).isTrue();
        assertThat(current.isPhoneVerified()).isTrue();
    }

    @Test
    void basic_info_update_allows_an_existing_missing_phone_without_looking_up_null() {
        User current = user(7L, "current_user", "current@example.test", null);
        current.setEmailVerified(true);
        BasicInfoUpdateRequest request = new BasicInfoUpdateRequest();
        request.setUsername("renamed_user");
        when(userRepository.findByIdForAccountUpdate(7L)).thenReturn(Optional.of(current));
        when(userRepository.save(org.mockito.ArgumentMatchers.any(User.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        var updated = service.updateBasicInfo(7L, request);

        assertThat(updated.getUsername()).isEqualTo("renamed_user");
        assertThat(updated.getPhone()).isNull();
        assertThat(current.isEmailVerified()).isTrue();
        assertThat(current.isPhoneVerified()).isFalse();
        verify(userRepository, never()).findByPhone(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void basic_info_update_rejects_adding_a_phone_without_account_security_verification() {
        User current = user(7L, "current_user", "current@example.test", null);
        current.setEmailVerified(true);
        BasicInfoUpdateRequest request = new BasicInfoUpdateRequest();
        request.setPhone(PHONE);
        when(userRepository.findByIdForAccountUpdate(7L)).thenReturn(Optional.of(current));

        Throwable thrown = catchThrowable(() -> service.updateBasicInfo(7L, request));

        assertContactChangeRejected(thrown);
        assertThat(current.getPhone()).isNull();
        assertThat(current.isEmailVerified()).isTrue();
        assertThat(current.isPhoneVerified()).isFalse();
        verify(userRepository, never()).save(org.mockito.ArgumentMatchers.any(User.class));
        verify(userRepository, never()).findByPhone(org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void basic_info_update_allows_an_existing_missing_email_without_looking_up_null() {
        User current = user(7L, "current_user", null, PHONE);
        current.setPhoneVerified(true);
        BasicInfoUpdateRequest request = new BasicInfoUpdateRequest();
        request.setUsername("renamed_user");
        when(userRepository.findByIdForAccountUpdate(7L)).thenReturn(Optional.of(current));
        when(userRepository.findByUsername("renamed_user")).thenReturn(Optional.empty());
        when(userRepository.save(org.mockito.ArgumentMatchers.any(User.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        var updated = service.updateBasicInfo(7L, request);

        assertThat(updated.getEmail()).isNull();
        assertThat(current.isPhoneVerified()).isTrue();
        assertThat(current.isEmailVerified()).isFalse();
        verify(userRepository, never()).findByEmail(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void basic_info_update_rejects_adding_an_email_without_account_security_verification() {
        User current = user(7L, "current_user", null, PHONE);
        current.setPhoneVerified(true);
        BasicInfoUpdateRequest request = new BasicInfoUpdateRequest();
        request.setEmail("new@example.test");
        when(userRepository.findByIdForAccountUpdate(7L)).thenReturn(Optional.of(current));

        Throwable thrown = catchThrowable(() -> service.updateBasicInfo(7L, request));

        assertContactChangeRejected(thrown);
        assertThat(current.getEmail()).isNull();
        assertThat(current.isPhoneVerified()).isTrue();
        assertThat(current.isEmailVerified()).isFalse();
        verify(userRepository, never()).save(org.mockito.ArgumentMatchers.any(User.class));
        verify(userRepository, never()).findByEmail(org.mockito.ArgumentMatchers.anyString());
    }

    private static User user(Long id, String username, String email, String phone) {
        User user = new User();
        user.setId(id);
        user.setUsername(username);
        user.setEmail(email);
        user.setPhone(phone);
        return user;
    }

    private static void assertPhoneConflict(Throwable thrown) {
        assertThat(thrown).isInstanceOf(ResponseStatusException.class);
        ResponseStatusException exception = (ResponseStatusException) thrown;
        assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(exception.getReason()).isEqualTo("该手机号已被占用");
    }

    private static void assertContactChangeRejected(Throwable thrown) {
        assertThat(thrown).isInstanceOf(ResponseStatusException.class);
        ResponseStatusException exception = (ResponseStatusException) thrown;
        assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(exception.getReason()).isEqualTo("请在账号安全中验证后更换联系方式");
    }
}
