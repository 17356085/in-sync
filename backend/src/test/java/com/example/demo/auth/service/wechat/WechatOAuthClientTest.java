package com.example.demo.auth.service.wechat;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class WechatOAuthClientTest {
    @Test
    void exchangesCodeForAnApplicationScopedOpenId() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.weixin.qq.com");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(org.hamcrest.Matchers.startsWith("https://api.weixin.qq.com/sns/oauth2/access_token?")))
                .andExpect(queryParam("appid", "website-app"))
                .andExpect(queryParam("code", "approved-code"))
                .andExpect(queryParam("grant_type", "authorization_code"))
                .andRespond(withSuccess("{\"openid\":\"authorized-openid\",\"access_token\":\"provider-token\"}",
                        MediaType.TEXT_PLAIN));

        assertThat(client(builder).exchangeForExternalId("approved-code"))
                .isEqualTo("website-app:authorized-openid");
        server.verify();
    }

    @Test
    void rejectsAnErrorEnvelopeWithoutPropagatingProviderResponseDetails() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.weixin.qq.com");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(org.hamcrest.Matchers.startsWith("https://api.weixin.qq.com/sns/oauth2/access_token?")))
                .andRespond(withSuccess("{\"errcode\":40029,\"errmsg\":\"code expired\"}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client(builder).exchangeForExternalId("expired-code"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("无法完成微信授权")
                .hasNoCause();
        server.verify();
    }

    private WechatOAuthClient client(RestClient.Builder builder) {
        return new WechatOAuthClient(builder.build(), "website-app", "test-secret",
                "https://community.example.test/api/v1/auth/oauth/callback/wechat");
    }
}
