package com.example.app.shared;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.List;
import java.util.function.Function;

/**
 * Padrao de listagem paginada da API: { itens, pagina, tamanho, total }.
 * Toda listagem que pode crescer devolve isto (nunca uma lista sem limite).
 */
public record PageResponse<T>(List<T> itens, int pagina, int tamanho, long total) {

    public static final int DEFAULT_SIZE = 50;
    public static final int MAX_SIZE = 100;

    public static <E, T> PageResponse<T> of(Page<E> page, Function<E, T> mapper) {
        return new PageResponse<>(page.getContent().stream().map(mapper).toList(),
                page.getNumber(), page.getSize(), page.getTotalElements());
    }

    /** Pagina pedida pelo cliente, com limites (pagina >= 0, 1 <= tamanho <= MAX_SIZE). */
    public static Pageable pageable(int pagina, int tamanho, Sort sort) {
        return PageRequest.of(Math.max(0, pagina), Math.min(Math.max(1, tamanho), MAX_SIZE), sort);
    }
}
