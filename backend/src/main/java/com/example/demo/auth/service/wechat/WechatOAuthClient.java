package com.example.demo.auth.service.wechat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.time.Duration;

@Component
public class WechatOAuthClient {
    private final RestClient client;
    private final ObjectMapper json = new ObjectMapper();
    private final String appId;
    private final String appSecret;
    private final String redirectUri;

    @Autowired
    public WechatOAuthClient(
            @Value("${app.auth.oauth.wechat.app-id:}") String appId,
            @Value("${app.auth.oauth.wechat.app-secret:}") String appSecret,
            @Value("${app.auth.oauth.wechat.redirect-uri:}") String redirectUri) {
        this(defaultClient(), appId, appSecret, redirectUri);
    }

    WechatOAuthClient(RestClient client, String appId, String appSecret, String redirectUri) {
        this.client = client;
        this.appId = appId.trim();
        this.appSecret = appSecret.trim();
        this.redirectUri = redirectUri.trim();
    }

    public boolean isConfigured() {
        return StringUtils.hasText(appId) && StringUtils.hasText(appSecret) && StringUtils.hasText(redirectUri);
    }

    public String exchangeForExternalId(String code) {
        if (!isConfigured()) {
            throw new IllegalStateException("微信登录未配置");
        }
        try {
            String body = client.get().uri(builder -> builder.path("/sns/oauth2/access_token")
                    .queryParam("appid", "{appId}")
                    .queryParam("secret", "{secret}")
                    .queryParam("code", "{code}")
                    .queryParam("grant_type", "authorization_code")
                    .build(appId, appSecret, code)).retrieve().body(String.class);
            JsonNode result = json.readTree(body);
            if (result == null || !result.isObject() || (result.has("errcode") && result.path("errcode").asInt(-1) != 0)) {
                throw new IllegalStateException("微信拒绝了授权请求");
            }
            String openId = result.path("openid").textValue();
            if (!StringUtils.hasText(openId) || !StringUtils.hasText(result.path("access_token").textValue())
                    || appId.length() + openId.length() >= 255) {
                throw new IllegalStateException("微信授权响应缺少有效账号标识");
            }
            return appId + ":" + openId;
        } catch (Exception ex) {
            // The request URL carries the provider secret. Keep it out of higher-level errors.
            throw new IllegalStateException("无法完成微信授权");
        }
    }

    private static RestClient defaultClient() {
        var requests = new SimpleClientHttpRequestFactory();
        requests.setConnectTimeout(Duration.ofSeconds(3));
        requests.setReadTimeout(Duration.ofSeconds(5));
        return RestClient.builder().baseUrl("https://api.weixin.qq.com").requestFactory(requests).build();
    }
}
