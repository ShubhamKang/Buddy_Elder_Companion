package com.buddy.eldercompanion.email;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;

/**
 * Chooses the email sender from {@code app.mail.provider}. A provider with missing settings stops
 * the app from starting, so a misconfiguration is seen at once instead of emails silently failing.
 */
@Configuration
@EnableConfigurationProperties(AppMailProperties.class)
public class MailConfig {

    @Bean
    public EmailSender emailSender(AppMailProperties props, ObjectProvider<JavaMailSender> javaMailSender,
                                   @Value("${spring.mail.host:}") String smtpHost) {
        switch (props.provider()) {
            case "log":
                return new LogEmailSender();
            case "smtp": {
                requireFrom(props);
                // Spring creates a mail sender even for an empty host, so the host is checked directly.
                JavaMailSender mailer = javaMailSender.getIfAvailable();
                if (mailer == null || smtpHost.isBlank()) {
                    throw new IllegalStateException("APP_MAIL_PROVIDER=smtp needs SPRING_MAIL_HOST (and usually SPRING_MAIL_PORT)");
                }
                return new SmtpEmailSender(mailer, props.from(), props.fromName());
            }
            case "brevo": {
                requireFrom(props);
                String key = props.brevo().apiKey();
                if (key == null || key.isBlank()) {
                    throw new IllegalStateException("APP_MAIL_PROVIDER=brevo needs APP_MAIL_BREVO_API_KEY");
                }
                return BrevoEmailSender.create(BrevoEmailSender.builderWithTimeouts(), props.brevo().baseUrl(), key, props.from(), props.fromName());
            }
            default:
                throw new IllegalStateException("Unknown APP_MAIL_PROVIDER '" + props.provider() + "'; use log, smtp or brevo");
        }
    }

    private static void requireFrom(AppMailProperties props) {
        if (props.from() == null || props.from().isBlank()) {
            throw new IllegalStateException("APP_MAIL_PROVIDER=" + props.provider() + " needs APP_MAIL_FROM (a sender address)");
        }
    }
}
