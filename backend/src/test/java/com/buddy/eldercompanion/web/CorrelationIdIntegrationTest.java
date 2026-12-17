package com.buddy.eldercompanion.web;

import com.buddy.eldercompanion.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Every response carries an X-Correlation-Id, including error responses from the security layer. */
@AutoConfigureMockMvc
class CorrelationIdIntegrationTest extends AbstractIntegrationTest {

    private static final String HEADER = "X-Correlation-Id";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void generatesAnIdWhenTheClientSendsNone() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/ping"))
                .andExpect(status().isOk())
                .andExpect(header().exists(HEADER))
                .andReturn();
        assertThat(result.getResponse().getHeader(HEADER)).matches("[0-9a-f\\-]{36}");
    }

    @Test
    void echoesAWellFormedClientId() throws Exception {
        mockMvc.perform(get("/api/v1/ping").header(HEADER, "req-123.abc_DEF"))
                .andExpect(header().string(HEADER, "req-123.abc_DEF"));
    }

    @Test
    void replacesAMalformedClientId() throws Exception {
        String hostile = "bad id with spaces & <script>";
        MvcResult result = mockMvc.perform(get("/api/v1/ping").header(HEADER, hostile))
                .andExpect(header().exists(HEADER))
                .andReturn();
        assertThat(result.getResponse().getHeader(HEADER)).isNotEqualTo(hostile).matches("[0-9a-f\\-]{36}");
    }

    @Test
    void replacesAnOverlongClientId() throws Exception {
        String tooLong = "a".repeat(65);
        MvcResult result = mockMvc.perform(get("/api/v1/ping").header(HEADER, tooLong))
                .andReturn();
        assertThat(result.getResponse().getHeader(HEADER)).isNotEqualTo(tooLong).matches("[0-9a-f\\-]{36}");
    }

    @Test
    void isPresentOnUnauthorizedResponses() throws Exception {
        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists(HEADER));
    }
}
