package com.buddy.eldercompanion.email;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Binds {@code app.mail.*}. SMTP server settings use Spring's own {@code spring.mail.*}.
 *
 * @param provider  log (default), smtp or brevo
 * @param from      sender address; required for smtp and brevo
 * @param fromName  sender display name
 * @param publicUrl base URL of the web app, used for links in emails
 * @param timeZone  zone for times shown in emails (default Asia/Kolkata)
 */
@ConfigurationProperties(prefix = "app.mail")
public record AppMailProperties(String provider, String from, String fromName, String publicUrl, String timeZone, Brevo brevo) {

    public AppMailProperties {
        provider = provider == null || provider.isBlank() ? "log" : provider.trim().toLowerCase();
        fromName = fromName == null || fromName.isBlank() ? "Buddy" : fromName;
        publicUrl = publicUrl == null || publicUrl.isBlank() ? "http://localhost:3000" : publicUrl.replaceAll("/+$", "");
        timeZone = timeZone == null || timeZone.isBlank() ? "Asia/Kolkata" : timeZone;
        brevo = brevo == null ? new Brevo(null, null) : brevo;
    }

    /** @param baseUrl defaults to https://api.brevo.com */
    public record Brevo(String apiKey, String baseUrl) {
        public Brevo {
            baseUrl = baseUrl == null || baseUrl.isBlank() ? "https://api.brevo.com" : baseUrl;
        }
    }
}
