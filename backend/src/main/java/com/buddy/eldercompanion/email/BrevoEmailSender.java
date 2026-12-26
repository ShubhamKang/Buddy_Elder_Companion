package com.buddy.eldercompanion.email;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.util.List;

/**
 * Sends through Brevo's HTTPS API (free tier: 300 emails a day). Works on hosts that block SMTP,
 * such as Render and Railway free plans.
 */
public class BrevoEmailSender implements EmailSender {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Address(String email, String name) {
    }

    record Request(Address sender, List<Address> to, String subject, String textContent) {
    }

    private final RestClient client;
    private final Address sender;

    private BrevoEmailSender(RestClient client, Address sender) {
        this.client = client;
        this.sender = sender;
    }

    /** A builder whose connections time out quickly, so a slow provider cannot stall the dispatcher. */
    public static RestClient.Builder builderWithTimeouts() {
        SimpleClientHttpRequestFactory timeouts = new SimpleClientHttpRequestFactory();
        timeouts.setConnectTimeout(Duration.ofSeconds(5));
        timeouts.setReadTimeout(Duration.ofSeconds(10));
        return RestClient.builder().requestFactory(timeouts);
    }

    public static BrevoEmailSender create(RestClient.Builder builder, String baseUrl, String apiKey,
                                          String from, String fromName) {
        RestClient client = builder
                .baseUrl(baseUrl)
                .defaultHeader("api-key", apiKey)
                .defaultHeader("accept", MediaType.APPLICATION_JSON_VALUE)
                .build();
        return new BrevoEmailSender(client, new Address(from, fromName));
    }

    @Override
    public void send(OutgoingEmail email) {
        String name = email.toName() == null || email.toName().isBlank() ? null : email.toName();
        Request request = new Request(sender, List.of(new Address(email.to(), name)), email.subject(), email.body());
        try {
            client.post().uri("/v3/smtp/email").contentType(MediaType.APPLICATION_JSON).body(request)
                    .retrieve().toBodilessEntity();
        } catch (RestClientResponseException e) {
            HttpStatusCode status = e.getStatusCode();
            // 400 means Brevo rejected this message (for example an invalid address). A bad key (401, 403),
            // a rate limit (429) or an outage (5xx) can be fixed or can pass, so those are retried.
            boolean permanent = status.value() == 400;
            String reason = e.getResponseBodyAsString();
            reason = reason.length() > 300 ? reason.substring(0, 300) : reason;
            throw new EmailDeliveryException("Brevo returned " + status.value() + ": " + reason, permanent, e);
        } catch (RestClientException e) {
            throw new EmailDeliveryException("Could not reach Brevo: " + e.getMessage(), false, e);
        }
    }
}
