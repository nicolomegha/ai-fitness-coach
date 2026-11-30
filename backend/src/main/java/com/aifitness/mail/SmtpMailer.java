package com.aifitness.mail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

import com.aifitness.observability.AppMetrics;

/**
 * Invia tramite il server SMTP configurato ({@code MAIL_HOST}, {@code MAIL_PORT}...). Senza server configurato non
 * spedisce e lo scrive nel log, senza il contenuto (che contiene link di accesso). Un errore di invio non blocca
 * l'operazione dell'utente: chi chiama può offrire "invia di nuovo".
 */
@Component
public class SmtpMailer implements Mailer {

    private static final Logger log = LoggerFactory.getLogger(SmtpMailer.class);

    private final ObjectProvider<JavaMailSender> sender;
    private final boolean configured;
    private final String from;

    public SmtpMailer(ObjectProvider<JavaMailSender> sender,
                      @Value("${spring.mail.host:}") String host,
                      @Value("${app.mail.from:FormaAI <no-reply@formaai.local>}") String from) {
        this.sender = sender;
        this.configured = host != null && !host.isBlank();
        this.from = from;
    }

    @Override
    public boolean send(String to, String subject, String text) {
        JavaMailSender mail = configured ? sender.getIfAvailable() : null;
        if (mail == null) {
            log.warn("Email \"{}\" non inviata: server SMTP non configurato (MAIL_HOST)", subject);
            AppMetrics.mail("not_configured");
            return false;
        }
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(to);
        message.setSubject(subject);
        message.setText(text);
        try {
            mail.send(message);
            AppMetrics.mail("sent");
            return true;
        } catch (MailException e) {
            log.warn("Email \"{}\" non inviata: {}", subject, e.getClass().getSimpleName());
            AppMetrics.mail("failed");
            return false;
        }
    }
}
