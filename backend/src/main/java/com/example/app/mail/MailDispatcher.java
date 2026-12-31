package com.example.app.mail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/** Envio assincrono. Erros sao logados (sem o endereco completo), nunca propagados ao usuario. */
@Component
public class MailDispatcher {

    private static final Logger log = LoggerFactory.getLogger(MailDispatcher.class);

    private final EmailSender sender;

    public MailDispatcher(EmailSender sender) {
        this.sender = sender;
    }

    @Async
    public void send(String to, String subject, String body) {
        try {
            sender.send(to, subject, body);
        } catch (RuntimeException ex) {
            log.error("Falha ao enviar e-mail '{}' para {}", subject, EmailMask.mask(to), ex);
        }
    }
}
