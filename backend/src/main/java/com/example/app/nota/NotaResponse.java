package com.example.app.nota;

import java.time.Instant;

/** DTO de saida: a entidade JPA nunca sai pela API. */
public record NotaResponse(Long id, String titulo, Long criadoPor, Instant criadoEm) {

    static NotaResponse of(Nota n) {
        return new NotaResponse(n.getId(), n.getTitulo(), n.getCriadoPor(), n.getCriadoEm());
    }
}
