package com.buddy.eldercompanion.email;

import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.GreenMailUtil;
import com.icegreen.greenmail.util.ServerSetupTest;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SmtpEmailSenderTest {

    @RegisterExtension
    static final GreenMailExtension MAIL = new GreenMailExtension(ServerSetupTest.SMTP);

    private static JavaMailSenderImpl mailer(int port) {
        JavaMailSenderImpl mailer = new JavaMailSenderImpl();
        mailer.setHost("localhost");
        mailer.setPort(port);
        mailer.getJavaMailProperties().put("mail.smtp.connectiontimeout", "2000");
        mailer.getJavaMailProperties().put("mail.smtp.timeout", "2000");
        return mailer;
    }

    @Test
    void sendsAPlainTextEmailFromTheConfiguredSender() throws Exception {
        SmtpEmailSender sender = new SmtpEmailSender(mailer(ServerSetupTest.SMTP.getPort()), "alerts@buddy.test", "Buddy");

        sender.send(new OutgoingEmail("asha@example.com", "Asha Rao", "SOS from Ravi", "Ravi needs help.\nCall him."));

        MimeMessage[] received = MAIL.getReceivedMessages();
        assertThat(received).hasSize(1);
        MimeMessage m = received[0];
        assertThat(m.getSubject()).isEqualTo("SOS from Ravi");
        assertThat(((InternetAddress) m.getFrom()[0]).getAddress()).isEqualTo("alerts@buddy.test");
        assertThat(((InternetAddress) m.getFrom()[0]).getPersonal()).isEqualTo("Buddy");
        assertThat(((InternetAddress) m.getAllRecipients()[0]).getAddress()).isEqualTo("asha@example.com");
        assertThat(((InternetAddress) m.getAllRecipients()[0]).getPersonal()).isEqualTo("Asha Rao");
        assertThat(m.getContentType()).startsWith("text/plain");
        assertThat(GreenMailUtil.getBody(m).replace("\r\n", "\n").trim()).isEqualTo("Ravi needs help.\nCall him.");
    }

    @Test
    void keepsNonEnglishCharactersIntact() throws Exception {
        SmtpEmailSender sender = new SmtpEmailSender(mailer(ServerSetupTest.SMTP.getPort()), "alerts@buddy.test", "Buddy");

        sender.send(new OutgoingEmail("asha@example.com", "आशा", "दवाई का समय", "दवाई लें"));

        MimeMessage m = MAIL.getReceivedMessages()[0];
        assertThat(m.getSubject()).isEqualTo("दवाई का समय");
        assertThat(((InternetAddress) m.getAllRecipients()[0]).getPersonal()).isEqualTo("आशा");
    }

    @Test
    void anUnreachableServerIsATemporaryFailure() {
        SmtpEmailSender sender = new SmtpEmailSender(mailer(1), "alerts@buddy.test", "Buddy");

        assertThatThrownBy(() -> sender.send(new OutgoingEmail("asha@example.com", null, "Subject", "Body")))
                .isInstanceOfSatisfying(EmailDeliveryException.class, e -> assertThat(e.isPermanent()).isFalse());
    }

    @Test
    void anAddressThatCannotBeParsedIsAPermanentFailure() {
        SmtpEmailSender sender = new SmtpEmailSender(mailer(ServerSetupTest.SMTP.getPort()), "alerts@buddy.test", "Buddy");

        assertThatThrownBy(() -> sender.send(new OutgoingEmail("not an address@@", null, "Subject", "Body")))
                .isInstanceOfSatisfying(EmailDeliveryException.class, e -> assertThat(e.isPermanent()).isTrue());
    }
}
