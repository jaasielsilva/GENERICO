package com.example.app.architecture;

import com.example.app.tenant.TenantScopedEntity;
import com.tngtech.archunit.base.DescribedPredicate;
import com.example.app.user.UsuarioRepository;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.repository.Repository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.RestController;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Regras do CLAUDE.md verificadas no build. Se uma falhar, corrija o codigo; nao afrouxe a regra sem um ADR.
 */
class ArchitectureTest {

    private static final String BASE = "com.example.app";
    /** Pacotes de infraestrutura cujas entidades NAO sao de negocio (sao globais ou anteriores ao tenant). */
    private static final String[] PACOTES_GLOBAIS = {
            BASE + ".auth..", BASE + ".user..", BASE + ".tenant..", BASE + ".audit.."};

    private static JavaClasses classes;

    @BeforeAll
    static void importar() {
        classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages(BASE);
    }

    @Test
    void controllerNaoAcessaRepositorio() {
        noClasses().that().areAnnotatedWith(RestController.class)
                .should().dependOnClassesThat().areAssignableTo(Repository.class)
                .because("controller so recebe e responde; a regra e o acesso a dados ficam no service (regra 5)")
                .check(classes);
    }

    @Test
    void controllerNaoAbreTransacao() {
        noClasses().that().areAnnotatedWith(RestController.class)
                .should().beAnnotatedWith(Transactional.class)
                .because("@Transactional fica no service (regra 5)")
                .check(classes);
        methods().that().areDeclaredInClassesThat().areAnnotatedWith(RestController.class)
                .should().notBeAnnotatedWith(Transactional.class)
                .because("@Transactional fica no service (regra 5)")
                .check(classes);
    }

    @Test
    void entidadeDeNegocioTemTenant() {
        classes().that().areAnnotatedWith(Entity.class)
                .and().resideOutsideOfPackages(PACOTES_GLOBAIS)
                .should().beAssignableTo(TenantScopedEntity.class)
                .because("toda entidade de negocio e isolada por tenant (regra 7)")
                .check(classes);
    }

    @Test
    void ninguemUsaEntityManagerFind() {
        noClasses().should().callMethodWhere(DescribedPredicate.describe("EntityManager.find/getReference",
                        call -> call.getTarget().getOwner().isAssignableTo(EntityManager.class)
                                && (call.getTarget().getName().equals("find")
                                || call.getTarget().getName().equals("getReference"))))
                .because("EntityManager.find/getReference nao aplicam o filtro de tenant (regra 7)")
                .check(classes);
    }

    @Test
    void usuarioGlobalSoNosPacotesDeAutenticacao() {
        // Usuario NAO e filtrado por tenant (o login busca por e-mail antes de saber o tenant). Fora de auth/user,
        // o repositorio global vazaria usuarios de outros tenants: telas de gestao devem filtrar pelo tenant do token.
        noClasses().that().resideOutsideOfPackages(BASE + ".auth..", BASE + ".user..", BASE + ".security..")
                .should().dependOnClassesThat().areAssignableTo(UsuarioRepository.class)
                .because("o repositorio de usuarios e global (sem filtro de tenant); veja GEN-M05")
                .check(classes);
    }
}
