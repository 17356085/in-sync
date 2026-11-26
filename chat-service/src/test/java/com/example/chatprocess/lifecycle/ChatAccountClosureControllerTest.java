package com.example.chatprocess.lifecycle;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.demo.chat.lifecycle.ChatAccountClosure;
import com.example.demo.common.GlobalExceptionHandler;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

class ChatAccountClosureControllerTest {
    private ChatAccountClosure closure;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        closure = mock(ChatAccountClosure.class);
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        mockMvc = MockMvcBuilders.standaloneSetup(new ChatAccountClosureController(closure))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setValidator(validator)
                .build();
    }

    @Test
    void closes_the_requested_account_and_is_safe_to_retry() throws Exception {
        String body = "{\"userId\":7}";

        mockMvc.perform(post("/internal/v1/chat/account-closure")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNoContent())
                .andExpect(header().string("Cache-Control", "no-store"));
        mockMvc.perform(post("/internal/v1/chat/account-closure")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNoContent());

        verify(closure, times(2)).close(7L);
    }

    @Test
    void rejects_non_positive_account_ids_before_cleanup() throws Exception {
        mockMvc.perform(post("/internal/v1/chat/account-closure")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"userId\":0}"))
                .andExpect(status().isBadRequest());

        verify(closure, never()).close(0L);
    }
}
