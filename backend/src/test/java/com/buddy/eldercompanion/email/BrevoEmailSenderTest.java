package com.buddy.eldercompanion.email;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class BrevoEmailSenderTest {

    private static final String URL = "https://api.brevo.test/v3/smtp/email";
    private static final String KEY = "xkeysib-secret-test-key";

    private MockRestServiceServer server;
    private BrevoEmailSender sender;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        sender = BrevoEmailSender.create(builder, "https://api.brevo.test", KEY, "alerts@buddy.test", "Buddy");
    }

    private void expectSendReturning(HttpStatus status, String body) {
        server.expect(requestTo(URL)).andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(status).contentType(MediaType.APPLICATION_JSON).body(body));
    }

    private static OutgoingEmail email() {
        return new OutgoingEmail("asha@example.com", "Asha Rao", "SOS from Ravi", "Ravi needs help.");
    }

    @Test
    void postsThePlainTextEmailWithTheApiKey() {
        server.expect(requestTo(URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("api-key", KEY))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().json("""
                        {"sender":{"email":"alerts@buddy.test","name":"Buddy"},
                         "to":[{"email":"asha@example.com","name":"Asha Rao"}],
                         "subject":"SOS from Ravi",
                         "textContent":"Ravi needs help."}
                        """, true))
                .andRespond(withSuccess("{\"messageId\":\"<abc@smtp-relay>\"}", MediaType.APPLICATION_JSON));

        sender.send(email());

        server.verify();
    }

    @Test
    void leavesOutTheNameWhenThereIsNone() {
        server.expect(requestTo(URL))
                .andExpect(content().json("{\"to\":[{\"email\":\"asha@example.com\"}]}", false))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        sender.send(new OutgoingEmail("asha@example.com", null, "Subject", "Body"));

        server.verify();
    }

    @Test
    void aRejectedRequestIsAPermanentFailureWithBrevosReason() {
        expectSendReturning(HttpStatus.BAD_REQUEST, "{\"code\":\"invalid_parameter\",\"message\":\"email is not valid in to\"}");

        assertThatThrownBy(() -> sender.send(email()))
                .isInstanceOfSatisfying(EmailDeliveryException.class, e -> {
                    assertThat(e.isPermanent()).isTrue();
                    assertThat(e.getMessage()).contains("400").contains("email is not valid in to");
                });
    }

    @Test
    void aBadApiKeyIsRetriedSoFixingTheSettingStillDeliversTheEmail() {
        expectSendReturning(HttpStatus.UNAUTHORIZED, "{\"code\":\"unauthorized\",\"message\":\"Key not found\"}");

        assertThatThrownBy(() -> sender.send(email()))
                .isInstanceOfSatisfying(EmailDeliveryException.class, e -> {
                    assertThat(e.isPermanent()).isFalse();
                    assertThat(e.getMessage()).doesNotContain(KEY);
                });
    }

    @Test
    void rateLimitsAndServerErrorsAreRetried() {
        expectSendReturning(HttpStatus.TOO_MANY_REQUESTS, "{}");
        assertThatThrownBy(() -> sender.send(email()))
                .isInstanceOfSatisfying(EmailDeliveryException.class, e -> assertThat(e.isPermanent()).isFalse());

        server.reset();
        expectSendReturning(HttpStatus.SERVICE_UNAVAILABLE, "<html>down</html>");
        assertThatThrownBy(() -> sender.send(email()))
                .isInstanceOfSatisfying(EmailDeliveryException.class, e -> assertThat(e.isPermanent()).isFalse());
    }
}
