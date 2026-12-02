package com.example.demo.auth.controller;

import com.example.demo.auth.service.apple.AppleClientSecretService;
import com.example.demo.auth.service.wechat.WechatOAuthClient;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class LoginOptionsControllerTest {
    @Test
    void omitsUnconfiguredMethods() throws Exception {
        var environment = new MockEnvironment()
                .withProperty("app.auth.oauth.github.client-id", "public-id")
                .withProperty("app.auth.oauth.wechat.app-id", "wechat-id");
        var apple = AppleClientSecretService.forTest("", "", "", "", 600);

        var wechat = new WechatOAuthClient("wechat-id", "", "");
        MockMvcBuilders.standaloneSetup(new LoginOptionsController(environment, apple, wechat)).build()
                .perform(get("/api/v1/auth/login-options"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().json("""
                        {"codeChannels":[],"oauthProviders":[]}
                        """, org.springframework.test.json.JsonCompareMode.STRICT));
    }

    @Test
    void exposesOnlyConfiguredMethodNames() throws Exception {
        var environment = new MockEnvironment()
                .withProperty("app.auth.cognito.app-client-id", "client-id")
                .withProperty("app.auth.cognito.phone-otp-advertised", "false")
                .withProperty("app.auth.oauth.github.client-id", "public-id")
                .withProperty("app.auth.oauth.github.client-secret", "private-test-value")
                .withProperty("app.auth.oauth.github.redirect-uri", "https://example.test/github")
                .withProperty("app.auth.oauth.google.client-id", "google-id")
                .withProperty("app.auth.oauth.google.client-secret", "google-secret")
                .withProperty("app.auth.oauth.google.redirect-uri", "https://example.test/google");
        var apple = AppleClientSecretService.forTest("", "", "", "", 600);

        var wechat = new WechatOAuthClient("wechat-id", "wechat-secret", "https://example.test/wechat");
        MockMvcBuilders.standaloneSetup(new LoginOptionsController(environment, apple, wechat)).build()
                .perform(get("/api/v1/auth/login-options"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"codeChannels":["email"],"oauthProviders":["github","google","wechat"]}
                        """, org.springframework.test.json.JsonCompareMode.STRICT));
    }
}
