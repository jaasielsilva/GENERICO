package com.example.app.nota;

import com.example.app.security.AuthPrincipal;
import com.example.app.shared.BusinessException;
import com.example.app.shared.PageResponse;
import com.example.app.user.Papel;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MODULO DE EXEMPLO (apague no produto real). Padrao de servico: a regra de negocio e a transacao ficam aqui;
 * o controller so recebe e responde. O tenant nao aparece em lugar nenhum: o isolamento e automatico (@TenantId).
 */
@Service
public class NotaService {

    private final NotaRepository notas;

    public NotaService(NotaRepository notas) {
        this.notas = notas;
    }

    /** USER ve as proprias notas; ADMIN ve todas do proprio tenant. */
    @Transactional(readOnly = true)
    public PageResponse<NotaResponse> listar(AuthPrincipal user, Pageable pageable) {
        Page<Nota> page = user.papel() == Papel.ADMIN
                ? notas.findAll(pageable)
                : notas.findAllByCriadoPor(user.userId(), pageable);
        return PageResponse.of(page, NotaResponse::of);
    }

    @Transactional(readOnly = true)
    public NotaResponse buscar(Long id, AuthPrincipal user) {
        return NotaResponse.of(carregarComPermissao(id, user));
    }

    @Transactional
    public NotaResponse criar(String titulo, AuthPrincipal user) {
        return NotaResponse.of(notas.save(new Nota(titulo.trim(), user.userId())));
    }

    @Transactional
    public void apagar(Long id, AuthPrincipal user) {
        notas.delete(carregarComPermissao(id, user));
    }

    /** Outro tenant: 404 (o filtro nem encontra). Mesmo tenant, mas nota de outro USER: 403. */
    private Nota carregarComPermissao(Long id, AuthPrincipal user) {
        Nota nota = notas.findById(id).orElseThrow(() -> BusinessException.notFound("Nota nao encontrada"));
        if (!nota.getCriadoPor().equals(user.userId()) && user.papel() != Papel.ADMIN) {
            throw BusinessException.forbidden("Voce nao pode acessar esta nota");
        }
        return nota;
    }
}
