package com.example.app.mail;

import com.example.app.TestProps;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class AccountMailerTest {

    @Test
    void linkDeVerificacaoLevaOTokenNoFragmentoESemDadosDoUsuario() {
        MailDispatcher dispatcher = mock(MailDispatcher.class);
        AccountMailer mailer = new AccountMailer(dispatcher, TestProps.app(true));

        mailer.sendVerification("maria@exemplo.com", "tok/+=");

        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(dispatcher).send(eq("maria@exemplo.com"), eq("Confirme seu e-mail"), body.capture());
        assertThat(body.getValue())
                .contains("http://localhost:3000/verificar-email#token=tok%2F%2B%3D")
                .doesNotContain("?token=");
    }

    @Test
    void avisoDeSegurancaApontaParaARecuperacaoDeSenha() {
        MailDispatcher dispatcher = mock(MailDispatcher.class);
        new AccountMailer(dispatcher, TestProps.app(true)).sendSecurityNotice("a@b.com", "A senha da sua conta foi alterada.");

        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(dispatcher).send(eq("a@b.com"), eq("Alteracao de seguranca na sua conta"), body.capture());
        assertThat(body.getValue()).contains("A senha da sua conta foi alterada.", "/esqueci-senha");
    }

    @Test
    void mascaraDeEmailParaLog() {
        assertThat(EmailMask.mask("maria@exemplo.com")).isEqualTo("m***@exemplo.com");
        assertThat(EmailMask.mask("invalido")).isEqualTo("***");
        assertThat(EmailMask.mask(null)).isNull();
    }
}
