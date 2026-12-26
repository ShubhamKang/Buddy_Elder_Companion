package com.buddy.eldercompanion.email;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Chooses the email sender. Real providers are added in the next step. */
@Configuration
public class MailConfig {

    @Bean
    public EmailSender emailSender() {
        return new LogEmailSender();
    }
}
