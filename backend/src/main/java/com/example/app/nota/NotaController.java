package com.example.app.nota;

import com.example.app.security.AuthPrincipal;
import com.example.app.shared.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * MODULO DE EXEMPLO (apague no produto real). Padrao de controller: so recebe, valida a entrada (DTO record com
 * Bean Validation), chama o service e responde. Sem repositorio, sem @Transactional, sem regra de negocio aqui.
 */
@RestController
@RequestMapping("/api/v1/notas")
@PreAuthorize("isAuthenticated()")
public class NotaController {

    public record NotaRequest(@NotBlank @Size(max = 200) String titulo) {
    }

    private final NotaService service;

    public NotaController(NotaService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<NotaResponse> listar(@AuthenticationPrincipal AuthPrincipal user,
                                             @RequestParam(defaultValue = "0") int pagina,
                                             @RequestParam(defaultValue = "" + PageResponse.DEFAULT_SIZE) int tamanho) {
        return service.listar(user, PageResponse.pageable(pagina, tamanho,
                Sort.by(Sort.Direction.DESC, "criadoEm", "id")));
    }

    @GetMapping("/{id}")
    public NotaResponse buscar(@PathVariable Long id, @AuthenticationPrincipal AuthPrincipal user) {
        return service.buscar(id, user);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public NotaResponse criar(@AuthenticationPrincipal AuthPrincipal user, @Valid @RequestBody NotaRequest request) {
        return service.criar(request.titulo(), user);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void apagar(@PathVariable Long id, @AuthenticationPrincipal AuthPrincipal user) {
        service.apagar(id, user);
    }
}
