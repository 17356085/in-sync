package com.example.demo.auth.service.wechat;

import com.example.demo.auth.dto.OAuthProvider;
import com.example.demo.auth.service.oauth.common.AuthOAuthService;
import com.example.demo.auth.service.oauth.common.OAuthProviderHandler;
import com.example.demo.auth.service.oauth.common.OAuthUserProvisioningService;
import com.example.demo.user.entity.User;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class WechatOAuthHandler implements OAuthProviderHandler {
    private final AuthOAuthService authOAuthService;
    private final WechatOAuthClient wechatOAuthClient;
    private final OAuthUserProvisioningService provisioning;

    public WechatOAuthHandler(AuthOAuthService authOAuthService, WechatOAuthClient wechatOAuthClient,
                             OAuthUserProvisioningService provisioning) {
        this.authOAuthService = authOAuthService;
        this.wechatOAuthClient = wechatOAuthClient;
        this.provisioning = provisioning;
    }

    @Override
    public OAuthProvider provider() {
        return OAuthProvider.wechat;
    }

    @Override
    public String buildAuthorizeRedirect(String codeChallenge) {
        if (!wechatOAuthClient.isConfigured()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "微信登录未配置");
        }
        return authOAuthService.buildAuthorizeRedirect(OAuthProvider.wechat, codeChallenge);
    }

    @Override
    public String handleCallback(String code, String state, String error) {
        String codeChallenge = authOAuthService.consumeStateProof(OAuthProvider.wechat, state);
        if (codeChallenge == null) {
            return authOAuthService.buildProviderErrorRedirect(OAuthProvider.wechat, "OAuth state 无效或已过期");
        }
        if (error != null && !error.isBlank()) {
            return authOAuthService.buildProviderErrorRedirect(OAuthProvider.wechat, "微信授权未完成");
        }
        if (code == null || code.isBlank()) {
            return authOAuthService.buildProviderErrorRedirect(OAuthProvider.wechat, "缺少微信授权 code");
        }
        String externalId;
        try {
            externalId = wechatOAuthClient.exchangeForExternalId(code);
        } catch (IllegalStateException ex) {
            return authOAuthService.buildProviderErrorRedirect(OAuthProvider.wechat, "微信登录失败，请重试");
        }
        User user = provisioning.resolveOrCreateWechatUser(externalId);
        return authOAuthService.buildSuccessRedirect(OAuthProvider.wechat, user, codeChallenge);
    }
}
