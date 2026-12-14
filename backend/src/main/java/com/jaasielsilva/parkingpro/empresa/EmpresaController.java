package com.jaasielsilva.parkingpro.empresa;

import com.jaasielsilva.parkingpro.shared.BusinessException;
import com.jaasielsilva.parkingpro.shared.Fuso;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Empresas (estacionamentos) do tenant. Leitura para qualquer usuario logado; escrita so para ADMIN. */
@RestController
@RequestMapping("/api/v1/empresas")
public class EmpresaController {

    public record EmpresaRequest(
            @NotBlank @Size(max = 150) String nome,
            @Pattern(regexp = "^$|^[0-9./-]{14,18}$", message = "CNPJ invalido") String cnpj,
            Boolean ativa) {
    }

    public record EmpresaResponse(Long id, String nome, String cnpj, boolean ativa) {
        static EmpresaResponse of(Empresa e) {
            return new EmpresaResponse(e.getId(), e.getNome(), e.getCnpj(), e.isAtiva());
        }
    }

    private final EmpresaRepository empresas;

    public EmpresaController(EmpresaRepository empresas) {
        this.empresas = empresas;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<EmpresaResponse> listar() {
        return empresas.findAllByOrderByNomeAsc().stream().map(EmpresaResponse::of).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public EmpresaResponse criar(@Valid @RequestBody EmpresaRequest req) {
        String nome = req.nome().trim();
        if (empresas.existsByNomeIgnoreCase(nome)) {
            throw BusinessException.conflict("Ja existe uma empresa com este nome");
        }
        return EmpresaResponse.of(empresas.save(new Empresa(nome, cnpj(req))));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public EmpresaResponse atualizar(@PathVariable Long id, @Valid @RequestBody EmpresaRequest req) {
        Empresa e = empresas.findById(id).orElseThrow(() -> BusinessException.notFound("Empresa nao encontrada"));
        String nome = req.nome().trim();
        if (empresas.existsByNomeIgnoreCaseAndIdNot(nome, id)) {
            throw BusinessException.conflict("Ja existe uma empresa com este nome");
        }
        e.atualizar(nome, cnpj(req), req.ativa() == null || req.ativa());
        return EmpresaResponse.of(e);
    }

    private static String cnpj(EmpresaRequest req) {
        String d = Fuso.digitos(req.cnpj());
        if (!d.isEmpty() && d.length() != 14) {
            throw BusinessException.badRequest("CNPJ invalido");
        }
        return d.isEmpty() ? null : d;
    }
}
