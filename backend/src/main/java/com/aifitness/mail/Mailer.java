package com.aifitness.mail;

/** Invio di email di servizio (testo semplice). Interfaccia separata, così i test non spediscono nulla. */
public interface Mailer {

    /** @return {@code true} se l'email è stata consegnata al server SMTP */
    boolean send(String to, String subject, String text);
}
