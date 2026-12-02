package com.example.demo.auth.controller;

import com.example.demo.auth.dto.AuthCodeChannel;
import com.example.demo.auth.service.apple.AppleClientSecretService;
import com.example.demo.auth.dto.OAuthProvider;
import com.example.demo.auth.service.wechat.WechatOAuthClient;
import org.springframework.core.env.Environment;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;

@RestController
public class LoginOptionsController {
    private final Environment configuration;
    private final AppleClientSecretService appleClientSecret;
    private final WechatOAuthClient wechatOAuthClient;

    public LoginOptionsController(Environment configuration, AppleClientSecretService appleClientSecret,
                                  WechatOAuthClient wechatOAuthClient) {
        this.configuration = configuration;
        this.appleClientSecret = appleClientSecret;
        this.wechatOAuthClient = wechatOAuthClient;
    }

    @GetMapping("/api/v1/auth/login-options")
    public ResponseEntity<LoginOptions> loginOptions() {
        List<AuthCodeChannel> codeChannels = new ArrayList<>(2);
        if (hasValue("app.auth.cognito.app-client-id")) {
            if (configuration.getProperty("app.auth.cognito.phone-otp-advertised", Boolean.class, true)) {
                codeChannels.add(AuthCodeChannel.phone);
            }
            if (configuration.getProperty("app.auth.cognito.email-otp-advertised", Boolean.class, true)) {
                codeChannels.add(AuthCodeChannel.email);
            }
        }

        List<OAuthProvider> providers = new ArrayList<>(4);
        if (hasOAuthCredentials("github")) providers.add(OAuthProvider.github);
        if (hasOAuthCredentials("google")) providers.add(OAuthProvider.google);
        if (appleClientSecret.isConfigured() && hasValue("app.auth.oauth.apple.redirect-uri")) {
            providers.add(OAuthProvider.apple);
        }
        if (wechatOAuthClient.isConfigured()) providers.add(OAuthProvider.wechat);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new LoginOptions(codeChannels, providers));
    }

    private boolean hasOAuthCredentials(String provider) {
        String prefix = "app.auth.oauth." + provider;
        return hasValue(prefix + ".client-id") && hasValue(prefix + ".client-secret")
                && hasValue(prefix + ".redirect-uri");
    }

    private boolean hasValue(String key) {
        return StringUtils.hasText(configuration.getProperty(key));
    }

    public record LoginOptions(List<AuthCodeChannel> codeChannels, List<OAuthProvider> oauthProviders) {}
}
