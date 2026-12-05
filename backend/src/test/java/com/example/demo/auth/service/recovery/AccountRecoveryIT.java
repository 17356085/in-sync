package com.example.demo.auth.service.recovery;

import com.example.demo.auth.JwtTokenProvider;
import com.example.demo.auth.dto.CognitoAuthenticationResult;
import com.example.demo.auth.dto.CognitoAuthFlowResponse;
import com.example.demo.auth.service.otp.CognitoOtpClient;
import com.example.demo.user.entity.User;
import com.example.demo.user.repo.UserRepository;
import com.example.demo.user.service.CoreAccountClosure;
import com.example.demo.user.service.UserSettingsService;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.aot.DisabledInAotMode;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisabledInAotMode
@MockitoBean(types = StringRedisTemplate.class)
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:account_recovery;DB_CLOSE_DELAY=-1;MODE=MySQL;DATABASE_TO_UPPER=false",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "app.auth.verify.mode=off",
        "app.rate-limit.fail-closed=false"
})
class AccountRecoveryIT {
    private static final String OLD_PASSWORD = "ExistingPass123";
    private static final String NEW_PASSWORD = "NewRecoveryPass456";
    private static final String RESET = "/api/v1/auth/password-reset";
    private static final String VERIFY = "/api/v1/users/me/recovery-email";
    private static final String CONTACTS = "/api/v1/users/me/security/contacts";

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired PasswordEncoder passwords;
    @Autowired JwtTokenProvider tokens;
    @Autowired JdbcTemplate jdbc;
    @Autowired EmailRecoveryService emailRecovery;
    @Autowired SmsRecoveryService smsRecovery;
    @Autowired CoreAccountClosure closure;
    @Autowired UserSettingsService userSettings;
    @MockitoBean SmtpRecoveryMailer mailer;
    @MockitoBean CognitoOtpClient otp;

    @BeforeEach
    void configureMail() {
        when(mailer.isConfigured()).thenReturn(true);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS social_friend_requests (
                    low_id BIGINT, high_id BIGINT, requester_id BIGINT, state VARCHAR(12),
                    created_at TIMESTAMP, decided_at TIMESTAMP
                )
                """);
    }

    @Test
    void verifies_saved_email_then_resets_password_and_revokes_previous_session() throws Exception {
        User account = user(false);
        String oldToken = tokens.generateToken(account.getId(), account.getUsername());
        mvc.perform(get(VERIFY).header("Authorization", bearer(oldToken)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.verified").value(false));
        mvc.perform(post(VERIFY + "/request").header("Authorization", bearer(oldToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"" + OLD_PASSWORD + "\"}"))
                .andExpect(status().isAccepted());
        String verification = codeSentTo(account.getEmail(), false);
        reset(account.getEmail(), verification, NEW_PASSWORD).andExpect(status().isBadRequest());
        mvc.perform(post(VERIFY + "/confirm").header("Authorization", bearer(oldToken))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"" + verification + "\"}"))
                .andExpect(status().isNoContent());
        assertThat(users.findById(account.getId()).orElseThrow().isEmailVerified()).isTrue();

        requestReset(account.getEmail()).andExpect(status().isAccepted()).andExpect(content().string(""));
        String recoveryCode = codeSentTo(account.getEmail(), true);
        reset(account.getEmail(), recoveryCode, NEW_PASSWORD).andExpect(status().isNoContent());
        mvc.perform(get(VERIFY).header("Authorization", bearer(oldToken))).andExpect(status().isUnauthorized());
        reset(account.getEmail(), recoveryCode, NEW_PASSWORD).andExpect(status().isBadRequest());
        login(account.getEmail(), OLD_PASSWORD).andExpect(status().isUnauthorized());
        login(account.getEmail(), NEW_PASSWORD).andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
        User saved = users.findById(account.getId()).orElseThrow();
        assertThat(passwords.matches(NEW_PASSWORD, saved.getPasswordHash())).isTrue();
        assertThat(saved.getAuthVersion()).isEqualTo(1);
    }

    @Test
    void unverified_accounts_get_the_same_acknowledgment_as_unknown() throws Exception {
        User unverified = user(false);
        String unknown = UUID.randomUUID() + "@example.test";
        requestReset(unverified.getEmail()).andExpect(status().isAccepted()).andExpect(content().string(""));
        requestReset(unknown).andExpect(status().isAccepted()).andExpect(content().string(""));
        verify(mailer, after(250).never()).sendCode(eq(unverified.getEmail()), org.mockito.ArgumentMatchers.anyString(), eq(true));
        verify(mailer, after(250).never()).sendCode(eq(unknown), org.mockito.ArgumentMatchers.anyString(), eq(true));
    }

    @Test
    void issues_an_export_code_uniquely_to_the_verified_owner_and_consumes_it_once() throws Exception {
        User owner = user(true);
        User other = user(true);
        String token = tokens.generateToken(owner.getId(), owner.getUsername());
        String route = "/api/v1/users/me/data-export/email-code";

        mvc.perform(post(route)).andExpect(status().isUnauthorized());
        mvc.perform(post(route).header("Authorization", bearer(token))).andExpect(status().isAccepted());
        var code = ArgumentCaptor.forClass(String.class);
        verify(mailer, timeout(3000)).sendExportCode(eq(owner.getEmail()), code.capture());
        reset(owner.getEmail(), code.getValue(), NEW_PASSWORD).andExpect(status().isBadRequest());
        assertThatThrownBy(() -> emailRecovery.verifyExportCode(other.getId(), code.getValue()))
                .isInstanceOf(ResponseStatusException.class);
        assertThat(emailRecovery.verifyExportCode(owner.getId(), code.getValue())).isEqualTo(owner.getAuthVersion());
        assertThatThrownBy(() -> emailRecovery.verifyExportCode(owner.getId(), code.getValue()))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void a_verified_phone_can_authorize_export_without_email_and_the_proof_is_purpose_scoped() throws Exception {
        User account = user(false);
        account.setEmail(null);
        account.setPhone("13800019011");
        account.setPhoneVerified(true);
        User owner = users.saveAndFlush(account);
        String token = tokens.generateToken(owner.getId(), owner.getUsername());
        var proposed = new CognitoAuthFlowResponse();
        proposed.setChallengeName("SMS_OTP");
        proposed.setSession("export-phone-session");
        when(otp.initiateUserAuth(owner.getPhone(), "SMS_OTP")).thenReturn(proposed);
        when(otp.respondToChallenge("SMS_OTP", owner.getPhone(), Map.of("SMS_OTP_CODE", "123456"),
                proposed.getSession())).thenReturn(authenticated("sms-proof"));

        mvc.perform(post("/api/v1/users/me/data-export/phone-code")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isAccepted());
        assertThat(jdbc.queryForObject("SELECT purpose FROM account_phone_challenges WHERE user_id = ?",
                String.class, owner.getId())).isEqualTo("EXPORT");
        User other = user(false);
        assertThatThrownBy(() -> smsRecovery.verifyExportCode(other.getId(), "123456"))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> smsRecovery.verifyClosureCode(owner.getId(), "123456"))
                .isInstanceOf(ResponseStatusException.class);

        mvc.perform(post("/api/v1/users/me/data-export")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phoneCode\":\"123456\"}"))
                .andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM account_phone_challenges WHERE user_id = ?",
                Integer.class, owner.getId())).isZero();
        mvc.perform(post("/api/v1/users/me/data-export")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phoneCode\":\"123456\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void a_verified_phone_can_confirm_closure_without_email() throws Exception {
        jdbc.execute("CREATE TABLE IF NOT EXISTS popular_search_terms (account_id BIGINT)");
        jdbc.execute("CREATE TABLE IF NOT EXISTS account_closure_jobs (user_id BIGINT PRIMARY KEY,"
                + " requested_at TIMESTAMP NOT NULL, chat_completed_at TIMESTAMP, notification_completed_at TIMESTAMP)");
        User account = user(false);
        account.setEmail(null);
        account.setPhone("13800019012");
        account.setPhoneVerified(true);
        User owner = users.saveAndFlush(account);
        String token = tokens.generateToken(owner.getId(), owner.getUsername());
        var proposed = new CognitoAuthFlowResponse();
        proposed.setChallengeName("SMS_OTP");
        proposed.setSession("closure-phone-session");
        when(otp.initiateUserAuth(owner.getPhone(), "SMS_OTP")).thenReturn(proposed);
        when(otp.respondToChallenge("SMS_OTP", owner.getPhone(), Map.of("SMS_OTP_CODE", "123456"),
                proposed.getSession())).thenReturn(authenticated("sms-proof"));

        mvc.perform(post("/api/v1/users/me/account-closure/phone-code")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isAccepted());
        mvc.perform(post("/api/v1/users/me/account-closure")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmation\":\"注销账号\",\"phoneCode\":\"123456\"}"))
                .andExpect(status().isAccepted());
        assertThat(users.findById(owner.getId()).orElseThrow().isClosed()).isTrue();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM account_phone_challenges WHERE user_id = ?",
                Integer.class, owner.getId())).isZero();
    }

    @Test
    void closes_only_the_verified_owner_and_records_pending_owner_service_cleanup() throws Exception {
        jdbc.execute("CREATE TABLE IF NOT EXISTS popular_search_terms (account_id BIGINT)");
        jdbc.execute("CREATE TABLE IF NOT EXISTS account_closure_jobs (user_id BIGINT PRIMARY KEY,"
                + " requested_at TIMESTAMP NOT NULL, chat_completed_at TIMESTAMP, notification_completed_at TIMESTAMP)");
        User owner = user(true);
        User peer = user(true);
        String ownerToken = tokens.generateToken(owner.getId(), owner.getUsername());
        String peerToken = tokens.generateToken(peer.getId(), peer.getUsername());
        jdbc.update("INSERT INTO chat_blocks (blocker_id, blocked_id) VALUES (?, ?)", owner.getId(), peer.getId());
        jdbc.update("INSERT INTO popular_search_terms (account_id) VALUES (?), (?)", owner.getId(), peer.getId());
        jdbc.update("INSERT INTO account_phone_challenges (challenge_key, user_id, purpose, operation_id,"
                        + " contact_stamp, credential_stamp, provider_session, expires_at, remaining_attempts)"
                        + " VALUES (?, ?, 'EXPORT', ?, 'contact', 'credential', 'session', 9999999999, 5)",
                "EXPORT:" + owner.getId(), owner.getId(), UUID.randomUUID().toString());

        assertThatThrownBy(() -> closure.close(owner.getId(), owner.getAuthVersion() + 1))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        error -> assertThat(error.getStatusCode().value()).isEqualTo(401));

        String route = "/api/v1/users/me/account-closure";
        String data = "{\"confirmation\":\"注销账号\",\"currentPassword\":\"" + OLD_PASSWORD + "\"}";
        mvc.perform(post(route).contentType(MediaType.APPLICATION_JSON).content(data))
                .andExpect(status().isUnauthorized());
        mvc.perform(post(route).header("Authorization", bearer(ownerToken))
                        .contentType(MediaType.APPLICATION_JSON).content(data.replace("注销账号", "取消")))
                .andExpect(status().isBadRequest());
        mvc.perform(post(route).header("Authorization", bearer(ownerToken))
                        .contentType(MediaType.APPLICATION_JSON).content(data.replace(OLD_PASSWORD, "IncorrectPassword")))
                .andExpect(status().isBadRequest());
        mvc.perform(post(route).header("Authorization", bearer(ownerToken))
                        .contentType(MediaType.APPLICATION_JSON).content(data))
                .andExpect(status().isAccepted());

        User closed = users.findById(owner.getId()).orElseThrow();
        assertThat(closed.isClosed()).isTrue();
        assertThat(closed.getEmail()).isNull();
        assertThat(closed.getPhone()).isNull();
        assertThat(closed.getUsername()).isNotEqualTo(owner.getUsername());
        assertThat(userSettings.shouldDeliver(owner.getId(), "reply")).isFalse();
        assertThat(userSettings.shouldDeliver(peer.getId(), "reply")).isTrue();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM account_closure_jobs WHERE user_id = ?"
                        + " AND chat_completed_at IS NULL AND notification_completed_at IS NULL",
                Integer.class, owner.getId())).isEqualTo(1);
        assertThat(jdbc.queryForList("SELECT account_id FROM popular_search_terms", Long.class))
                .containsExactly(peer.getId());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM account_phone_challenges WHERE user_id = ?",
                Integer.class, owner.getId())).isZero();
        mvc.perform(get("/api/v1/users/" + owner.getId() + "/profile")).andExpect(status().isNotFound());
        mvc.perform(get(VERIFY).header("Authorization", bearer(ownerToken))).andExpect(status().isUnauthorized());
        mvc.perform(get(VERIFY).header("Authorization", bearer(peerToken))).andExpect(status().isOk());
        login(owner.getEmail(), OLD_PASSWORD).andExpect(status().isUnauthorized());
    }

    @Test
    void locks_out_a_challenge_after_five_bad_codes() throws Exception {
        User account = user(true);
        requestReset(account.getEmail()).andExpect(status().isAccepted());
        String correct = codeSentTo(account.getEmail(), true);
        String wrong = correct.equals("00000000") ? "10000000" : "00000000";
        for (int attempt = 0; attempt < 5; attempt++) {
            reset(account.getEmail(), wrong, NEW_PASSWORD).andExpect(status().isBadRequest());
        }
        reset(account.getEmail(), correct, NEW_PASSWORD).andExpect(status().isBadRequest());
        login(account.getEmail(), OLD_PASSWORD).andExpect(status().isOk());
    }

    @Test
    void rejects_expired_code_and_code_from_a_replaced_contact() throws Exception {
        User expired = user(true);
        requestReset(expired.getEmail()).andExpect(status().isAccepted());
        String expiredCode = codeSentTo(expired.getEmail(), true);
        jdbc.update("UPDATE account_email_challenges SET expires_at = 0 WHERE challenge_key = ?", "RESET:" + expired.getId());
        reset(expired.getEmail(), expiredCode, NEW_PASSWORD).andExpect(status().isBadRequest());

        User moved = user(true);
        requestReset(moved.getEmail()).andExpect(status().isAccepted());
        String staleCode = codeSentTo(moved.getEmail(), true);
        String token = tokens.generateToken(moved.getId(), moved.getUsername());
        String replacement = UUID.randomUUID() + "@example.test";
        requestContact("email", token, replacement).andExpect(status().isAccepted());
        confirmContact("email", token, replacement, emailChangeCode(replacement)).andExpect(status().isNoContent());
        reset(moved.getEmail(), staleCode, NEW_PASSWORD).andExpect(status().isBadRequest());
        reset(replacement, staleCode, NEW_PASSWORD).andExpect(status().isBadRequest());
    }

    @Test
    void email_replacement_requires_new_address_proof_and_preserves_old_contact_until_commit() throws Exception {
        User account = user(true);
        String token = tokens.generateToken(account.getId(), account.getUsername());
        String candidate = UUID.randomUUID() + "@example.test";
        mvc.perform(patch("/api/v1/users/me/basic").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + candidate + "\"}"))
                .andExpect(status().isBadRequest());
        requestContact("email", token, candidate).andExpect(status().isAccepted());
        String code = emailChangeCode(candidate);
        confirmContact("email", token, "mismatch@example.test", code).andExpect(status().isBadRequest());
        var before = users.findById(account.getId()).orElseThrow();
        assertThat(before.getEmail()).isEqualTo(account.getEmail());
        assertThat(before.isEmailVerified()).isTrue();
        confirmContact("email", token, candidate, code).andExpect(status().isNoContent());
        mvc.perform(get(CONTACTS).header("Authorization", bearer(token))).andExpect(status().isUnauthorized());
        login(candidate, OLD_PASSWORD).andExpect(status().isOk());
        login(account.getEmail(), OLD_PASSWORD).andExpect(status().isUnauthorized());
        var after = users.findById(account.getId()).orElseThrow();
        assertThat(after.getEmail()).isEqualTo(candidate);
        assertThat(after.isEmailVerified()).isTrue();
    }

    @Test
    void sms_replacement_proves_a_service_owned_challenge_without_provisioning_a_second_account() throws Exception {
        User account = user(true);
        String token = tokens.generateToken(account.getId(), account.getUsername());
        String candidate = "13800019001";
        long before = users.count();
        var proposed = new CognitoAuthFlowResponse();
        proposed.setChallengeName("SMS_OTP");
        proposed.setSession("contact-proof-provider-session");
        when(otp.initiateUserAuth(candidate, "SMS_OTP")).thenReturn(proposed);
        var proof = new CognitoAuthFlowResponse();
        var credentials = new CognitoAuthenticationResult();
        credentials.setAccessToken("synthetic-provider-proof");
        proof.setAuthenticationResult(credentials);
        when(otp.respondToChallenge("SMS_OTP", candidate, Map.of("SMS_OTP_CODE", "123456"),
                proposed.getSession())).thenReturn(proof);

        requestContact("phone", token, candidate).andExpect(status().isAccepted()).andExpect(content().string(""));
        confirmContact("phone", token, "13800019002", "123456").andExpect(status().isBadRequest());
        assertThat(users.findById(account.getId()).orElseThrow().getPhone()).isNull();
        confirmContact("phone", token, candidate, "123456").andExpect(status().isNoContent());
        assertThat(users.count()).isEqualTo(before);
        var after = users.findById(account.getId()).orElseThrow();
        assertThat(after.getPhone()).isEqualTo(candidate);
        assertThat(after.isPhoneVerified()).isTrue();
        mvc.perform(get(CONTACTS).header("Authorization", bearer(token))).andExpect(status().isUnauthorized());
    }

    @Test
    void phone_only_account_can_use_old_sms_to_set_and_verify_new_email() throws Exception {
        User account = user(false);
        account.setEmail(null);
        account.setPhone("13800019013");
        account.setPhoneVerified(true);
        User owner = users.saveAndFlush(account);
        String token = tokens.generateToken(owner.getId(), owner.getUsername());
        var identity = new CognitoAuthFlowResponse();
        identity.setChallengeName("SMS_OTP");
        identity.setSession("identity-phone-session");
        when(otp.initiateUserAuth(owner.getPhone(), "SMS_OTP")).thenReturn(identity);
        when(otp.respondToChallenge("SMS_OTP", owner.getPhone(), Map.of("SMS_OTP_CODE", "12345678"),
                identity.getSession())).thenReturn(authenticated("identity-proof"));

        mvc.perform(post(CONTACTS + "/email/identity-code").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"channel\":\"phone\"}"))
                .andExpect(status().isAccepted());
        assertThat(jdbc.queryForObject("SELECT purpose FROM account_phone_challenges WHERE user_id = ?",
                String.class, owner.getId())).isEqualTo("CHANGE_EMAIL");

        String candidate = UUID.randomUUID() + "@example.test";
        requestContactProof("email", token, candidate, "\"phoneCode\":\"12345678\"")
                .andExpect(status().isAccepted());
        String candidateCode = emailChangeCode(candidate);
        confirmContact("email", token, candidate, "12345678").andExpect(status().isBadRequest());
        confirmContact("email", token, candidate, candidateCode).andExpect(status().isNoContent());

        User replaced = users.findById(owner.getId()).orElseThrow();
        assertThat(replaced.getEmail()).isEqualTo(candidate);
        assertThat(replaced.isEmailVerified()).isTrue();
        assertThat(replaced.getPhone()).isEqualTo(owner.getPhone());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM account_phone_challenges WHERE user_id = ?",
                Integer.class, owner.getId())).isZero();
    }

    @Test
    void verified_email_can_use_old_email_to_set_and_verify_new_phone() throws Exception {
        User account = user(true);
        User owner = users.saveAndFlush(account);
        String token = tokens.generateToken(owner.getId(), owner.getUsername());
        String identityCode = requestIdentityCode("phone", "email", token, owner.getEmail());
        String candidate = "13800019014";
        var proposed = new CognitoAuthFlowResponse();
        proposed.setChallengeName("SMS_OTP");
        proposed.setSession("replacement-phone-session");
        when(otp.initiateUserAuth(candidate, "SMS_OTP")).thenReturn(proposed);
        when(otp.respondToChallenge("SMS_OTP", candidate, Map.of("SMS_OTP_CODE", "123456"),
                proposed.getSession())).thenReturn(authenticated("replacement-proof"));

        requestContactProof("phone", token, candidate, "\"emailCode\":\"" + identityCode + "\"")
                .andExpect(status().isAccepted());
        confirmContact("phone", token, candidate, "123456").andExpect(status().isNoContent());

        User replaced = users.findById(owner.getId()).orElseThrow();
        assertThat(replaced.getPhone()).isEqualTo(candidate);
        assertThat(replaced.isPhoneVerified()).isTrue();
        assertThat(replaced.getEmail()).isEqualTo(owner.getEmail());
    }

    @Test
    void identity_proof_is_target_scoped_and_cannot_replace_the_next_candidate_code() throws Exception {
        User account = user(true);
        User owner = users.saveAndFlush(account);
        String token = tokens.generateToken(owner.getId(), owner.getUsername());
        String identityCode = requestIdentityCode("email", "email", token, owner.getEmail());

        requestContactProof("phone", token, "13800019015", "\"emailCode\":\"" + identityCode + "\"")
                .andExpect(status().isBadRequest());
        assertThat(users.findById(owner.getId()).orElseThrow().getPhone()).isNull();

        String candidate = UUID.randomUUID() + "@example.test";
        requestContactProof("email", token, candidate, "\"emailCode\":\"" + identityCode + "\"")
                .andExpect(status().isAccepted());
        String candidateCode = emailChangeCode(candidate);
        confirmContact("email", token, candidate, identityCode).andExpect(status().isBadRequest());
        confirmContact("email", token, candidate, candidateCode).andExpect(status().isNoContent());
    }

    @Test
    void only_one_concurrent_confirmation_can_change_credentials() throws Exception {
        User account = user(true);
        requestReset(account.getEmail()).andExpect(status().isAccepted());
        String code = codeSentTo(account.getEmail(), true);
        Callable<Integer> confirm = () -> reset(account.getEmail(), code, NEW_PASSWORD)
                .andReturn().getResponse().getStatus();
        try (var lane = Executors.newFixedThreadPool(2)) {
            var first = lane.submit(confirm);
            var second = lane.submit(confirm);
            assertThat(java.util.List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(204, 400);
        }
        assertThat(users.findById(account.getId()).orElseThrow().getAuthVersion()).isEqualTo(1);
    }

    private User user(boolean verified) {
        User user = new User();
        String suffix = UUID.randomUUID().toString();
        user.setUsername("recovery-" + suffix);
        user.setEmail(suffix + "@example.test");
        user.setEmailVerified(verified);
        user.setPasswordHash(passwords.encode(OLD_PASSWORD));
        return users.saveAndFlush(user);
    }

    private String codeSentTo(String email, boolean reset) {
        var code = ArgumentCaptor.forClass(String.class);
        verify(mailer, timeout(4000)).sendCode(eq(email), code.capture(), eq(reset));
        assertThat(code.getValue()).matches("[0-9]{8}");
        return code.getValue();
    }

    private String emailChangeCode(String candidate) {
        var code = ArgumentCaptor.forClass(String.class);
        verify(mailer, timeout(4000)).sendContactChangeCode(eq(candidate), code.capture());
        return code.getValue();
    }

    private String requestIdentityCode(String target, String channel, String token, String email) throws Exception {
        mvc.perform(post(CONTACTS + "/" + target + "/identity-code")
                        .header("Authorization", bearer(token)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"channel\":\"" + channel + "\"}"))
                .andExpect(status().isAccepted());
        var code = ArgumentCaptor.forClass(String.class);
        verify(mailer, timeout(4000)).sendContactIdentityCode(eq(email), code.capture(), eq(target));
        assertThat(code.getValue()).matches("[0-9]{8}");
        return code.getValue();
    }

    private ResultActions requestContact(String type, String token, String candidate) throws Exception {
        return mvc.perform(post(CONTACTS + "/" + type + "/request").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"value\":\"" + candidate + "\",\"currentPassword\":\"" + OLD_PASSWORD + "\"}"));
    }

    private ResultActions requestContactProof(String type, String token, String candidate, String proof) throws Exception {
        return mvc.perform(post(CONTACTS + "/" + type + "/request").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"value\":\"" + candidate + "\"," + proof + "}"));
    }

    private ResultActions confirmContact(String type, String token, String candidate, String code) throws Exception {
        return mvc.perform(post(CONTACTS + "/" + type + "/confirm").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"value\":\"" + candidate + "\",\"code\":\"" + code + "\"}"));
    }

    private ResultActions requestReset(String email) throws Exception {
        return mvc.perform(post(RESET + "/request").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\"}"));
    }

    private ResultActions reset(String email, String code, String password) throws Exception {
        return mvc.perform(post(RESET + "/confirm").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"code\":\"" + code + "\",\"newPassword\":\"" + password + "\"}"));
    }

    private ResultActions login(String email, String password) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"));
    }

    private static CognitoAuthFlowResponse authenticated(String accessToken) {
        var response = new CognitoAuthFlowResponse();
        var result = new CognitoAuthenticationResult();
        result.setAccessToken(accessToken);
        response.setAuthenticationResult(result);
        return response;
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }
}
