package com.jaasielsilva.parkingpro.shared;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;

/** Fuso do negocio (estacionamentos no Brasil). O banco guarda UTC; "hoje" e "mes" sao calculados neste fuso. */
public final class Fuso {

    public static final ZoneId BR = ZoneId.of("America/Sao_Paulo");

    private Fuso() {
    }

    public static LocalDate hoje() {
        return LocalDate.now(BR);
    }

    public static Instant inicioDoDia(LocalDate dia) {
        return dia.atStartOfDay(BR).toInstant();
    }

    public static Instant inicioDoMes(YearMonth mes) {
        return inicioDoDia(mes.atDay(1));
    }

    /** Remove tudo que nao for digito (CPF/CNPJ com mascara, por exemplo). */
    public static String digitos(String valor) {
        return valor == null ? "" : valor.replaceAll("\\D", "");
    }
}
