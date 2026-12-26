package com.buddy.eldercompanion.email;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.mail.MailSenderAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/** The sender is chosen by app.mail.provider, and a provider with missing settings stops start-up. */
class MailConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(MailSenderAutoConfiguration.class))
            .withUserConfiguration(MailConfig.class);

    @Test
    void logsEmailsWhenNoProviderIsSet() {
        runner.run(ctx -> assertThat(ctx.getBean(EmailSender.class)).isInstanceOf(LogEmailSender.class));
    }

    @Test
    void usesSmtpWhenConfigured() {
        runner.withPropertyValues("app.mail.provider=smtp", "app.mail.from=alerts@buddy.test", "spring.mail.host=localhost")
                .run(ctx -> assertThat(ctx.getBean(EmailSender.class)).isInstanceOf(SmtpEmailSender.class));
    }

    @Test
    void usesBrevoWhenConfigured() {
        runner.withPropertyValues("app.mail.provider=brevo", "app.mail.from=alerts@buddy.test", "app.mail.brevo.api-key=k")
                .run(ctx -> assertThat(ctx.getBean(EmailSender.class)).isInstanceOf(BrevoEmailSender.class));
    }

    @Test
    void smtpWithoutAHostStopsStartUp() {
        runner.withPropertyValues("app.mail.provider=smtp", "app.mail.from=alerts@buddy.test")
                .run(ctx -> assertThat(ctx).hasFailed().getFailure().rootCause().hasMessageContaining("SPRING_MAIL_HOST"));
    }

    @Test
    void smtpWithAnEmptyHostStopsStartUp() {
        // application.yml defaults the host to an empty value, which must count as missing.
        runner.withPropertyValues("app.mail.provider=smtp", "app.mail.from=alerts@buddy.test", "spring.mail.host=")
                .run(ctx -> assertThat(ctx).hasFailed().getFailure().rootCause().hasMessageContaining("SPRING_MAIL_HOST"));
    }

    @Test
    void brevoWithAnEmptyApiKeyStopsStartUp() {
        runner.withPropertyValues("app.mail.provider=brevo", "app.mail.from=alerts@buddy.test", "app.mail.brevo.api-key=")
                .run(ctx -> assertThat(ctx).hasFailed().getFailure().rootCause().hasMessageContaining("APP_MAIL_BREVO_API_KEY"));
    }

    @Test
    void brevoWithoutAnApiKeyStopsStartUp() {
        runner.withPropertyValues("app.mail.provider=brevo", "app.mail.from=alerts@buddy.test")
                .run(ctx -> assertThat(ctx).hasFailed().getFailure().rootCause().hasMessageContaining("APP_MAIL_BREVO_API_KEY"));
    }

    @Test
    void aRealProviderWithoutAFromAddressStopsStartUp() {
        runner.withPropertyValues("app.mail.provider=brevo", "app.mail.brevo.api-key=k")
                .run(ctx -> assertThat(ctx).hasFailed().getFailure().rootCause().hasMessageContaining("APP_MAIL_FROM"));
    }

    @Test
    void anUnknownProviderStopsStartUp() {
        runner.withPropertyValues("app.mail.provider=sendmail")
                .run(ctx -> assertThat(ctx).hasFailed().getFailure().rootCause().hasMessageContaining("APP_MAIL_PROVIDER"));
    }
}
