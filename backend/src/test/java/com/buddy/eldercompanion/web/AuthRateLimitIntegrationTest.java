package com.buddy.eldercompanion.web;

import com.buddy.eldercompanion.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Brute-force protection on the unauthenticated auth endpoints (3 requests per window in this test). */
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "app.rate-limit.auth.max-requests=3",
        "app.rate-limit.auth.window-seconds=60"
})
class AuthRateLimitIntegrationTest extends AbstractIntegrationTest {

    private static final String BAD_LOGIN = "{\"email\":\"nobody@example.com\",\"password\":\"wrong-password\"}";

    @Autowired
    private MockMvc mockMvc;

    private static RequestPostProcessor fromIp(String ip) {
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }

    private void login(String ip) throws Exception {
        mockMvc.perform(post("/api/v1/auth/login").with(fromIp(ip))
                .contentType(MediaType.APPLICATION_JSON).content(BAD_LOGIN));
    }

    @Test
    void blocksRepeatedLoginAttemptsFromOneAddress() throws Exception {
        String ip = "10.0.1.1";
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(post("/api/v1/auth/login").with(fromIp(ip))
                            .contentType(MediaType.APPLICATION_JSON).content(BAD_LOGIN))
                    .andExpect(status().isUnauthorized());
        }
        mockMvc.perform(post("/api/v1/auth/login").with(fromIp(ip))
                        .contentType(MediaType.APPLICATION_JSON).content(BAD_LOGIN))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(header().exists("X-Correlation-Id"))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.message").value("Too many requests. Please try again later."));
    }

    @Test
    void countsLoginRegisterAndRefreshTogether() throws Exception {
        String ip = "10.0.2.1";
        login(ip);
        mockMvc.perform(post("/api/v1/auth/register").with(fromIp(ip))
                .contentType(MediaType.APPLICATION_JSON).content("{}"));
        mockMvc.perform(post("/api/v1/auth/refresh").with(fromIp(ip))
                .contentType(MediaType.APPLICATION_JSON).content("{}"));
        mockMvc.perform(post("/api/v1/auth/login").with(fromIp(ip))
                        .contentType(MediaType.APPLICATION_JSON).content(BAD_LOGIN))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void limitsEachAddressSeparately() throws Exception {
        for (int i = 0; i < 4; i++) {
            login("10.0.3.1");
        }
        mockMvc.perform(post("/api/v1/auth/login").with(fromIp("10.0.3.2"))
                        .contentType(MediaType.APPLICATION_JSON).content(BAD_LOGIN))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void cannotBeBypassedWithASpoofedForwardedForHeader() throws Exception {
        String ip = "10.0.4.1";
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(post("/api/v1/auth/login").with(fromIp(ip))
                    .header("X-Forwarded-For", "203.0.113." + i)
                    .contentType(MediaType.APPLICATION_JSON).content(BAD_LOGIN));
        }
        mockMvc.perform(post("/api/v1/auth/login").with(fromIp(ip))
                        .header("X-Forwarded-For", "203.0.113.99")
                        .contentType(MediaType.APPLICATION_JSON).content(BAD_LOGIN))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void doesNotLimitOtherEndpoints() throws Exception {
        for (int i = 0; i < 10; i++) {
            mockMvc.perform(get("/api/v1/ping").with(fromIp("10.0.5.1")))
                    .andExpect(status().isOk());
        }
    }
}
