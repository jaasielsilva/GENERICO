package com.example.app.mail;

import com.example.app.config.AppProperties;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * E-mails de conta.
 * - Saem DEPOIS do commit da transacao (se houver uma): nunca se envia um link cujo token nao foi gravado.
 * - O envio e assincrono ({@link MailDispatcher}): nao atrasa a resposta nem revela pelo tempo se o e-mail existe.
 * - O token vai no FRAGMENTO da URL (#token=...), que o navegador nao envia ao servidor: ele nao fica no log do nginx.
 * - O corpo nao inclui dados digitados pelo usuario (ex.: nome), para o cadastro nao virar ferramenta de phishing.
 */
@Component
public class AccountMailer {

    private final MailDispatcher dispatcher;
    private final String baseUrl;

    public AccountMailer(MailDispatcher dispatcher, AppProperties props) {
        this.dispatcher = dispatcher;
        this.baseUrl = props.baseUrl().replaceAll("/+$", "");
    }

    public void sendVerification(String to, String token) {
        afterCommit(to, "Confirme seu e-mail",
                "Ola!\n\nConfirme seu e-mail para ativar sua conta (o link vale por 24 horas):\n"
                        + link("/verificar-email", token)
                        + "\n\nSe voce nao criou esta conta, ignore esta mensagem.");
    }

    public void sendPasswordReset(String to, String token) {
        afterCommit(to, "Redefinicao de senha",
                "Ola.\n\nRecebemos um pedido para redefinir sua senha. Use o link abaixo (vale por 1 hora, uso unico):\n"
                        + link("/redefinir-senha", token)
                        + "\n\nSe voce nao pediu isso, ignore esta mensagem: sua senha continua a mesma.");
    }

    /** Aviso de mudanca de seguranca na conta (senha, MFA). O texto e fixo, escrito pelo servidor. */
    public void sendSecurityNotice(String to, String what) {
        afterCommit(to, "Alteracao de seguranca na sua conta",
                "Ola.\n\n" + what + "\n\nSe foi voce, nao precisa fazer nada. Se nao foi, redefina sua senha agora "
                        + "pelo link \"Esqueci minha senha\" em " + baseUrl + "/esqueci-senha e fale com o suporte.");
    }

    private String link(String path, String token) {
        return baseUrl + path + "#token=" + URLEncoder.encode(token, StandardCharsets.UTF_8);
    }

    private void afterCommit(String to, String subject, String body) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    dispatcher.send(to, subject, body);
                }
            });
        } else {
            dispatcher.send(to, subject, body);
        }
    }
}
