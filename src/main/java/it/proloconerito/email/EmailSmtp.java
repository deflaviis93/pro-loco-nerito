package it.proloconerito.email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

import jakarta.mail.MessagingException;

/** Spedisce con il server SMTP di spring.mail.* (Aruba in produzione, Mailpit in locale). */
@Component
public class EmailSmtp implements InvioEmail {

    private static final Logger log = LoggerFactory.getLogger(EmailSmtp.class);

    private static final ClassPathResource LOGO = new ClassPathResource("static/img/logo.png");

    private final ObjectProvider<JavaMailSender> mailSender;
    private final ImpostazioniEmail impostazioni;

    public EmailSmtp(ObjectProvider<JavaMailSender> mailSender, ImpostazioniEmail impostazioni) {
        this.mailSender = mailSender;
        this.impostazioni = impostazioni;
    }

    @Override
    public void invia(Email email) {
        JavaMailSender sender = mailSender.getIfAvailable();
        if (sender == null || impostazioni.mittente() == null || impostazioni.mittente().isBlank()) {
            throw new EmailNonInviata("L'invio delle email non è configurato: avvisa l'amministratore.", null);
        }
        try {
            var messaggio = sender.createMimeMessage();
            var helper = new MimeMessageHelper(messaggio, true, "UTF-8");
            helper.setFrom(impostazioni.mittente());
            helper.setTo(email.destinatario());
            helper.setSubject(email.oggetto());
            helper.setText(email.testo(), email.html());
            // Il logo viaggia con il messaggio (cid:logo nell'HTML): niente immagini esterne da scaricare
            helper.addInline("logo", LOGO, "image/png");
            sender.send(messaggio);
        } catch (MailException | MessagingException e) {
            // Nel log niente link: contengono il token
            log.warn("Email \"{}\" non inviata: {}", email.oggetto(), e.getMessage());
            throw new EmailNonInviata("Non è stato possibile inviare l'email. Riprova più tardi.", e);
        }
    }
}
