package com.example.app.mail;

/** Mascara e-mail para log (dado pessoal): "maria@exemplo.com" vira "m***@exemplo.com". */
public final class EmailMask {

    private EmailMask() {
    }

    public static String mask(String email) {
        if (email == null) {
            return null;
        }
        int at = email.indexOf('@');
        if (at <= 0) {
            return "***";
        }
        return email.charAt(0) + "***" + email.substring(at);
    }
}
