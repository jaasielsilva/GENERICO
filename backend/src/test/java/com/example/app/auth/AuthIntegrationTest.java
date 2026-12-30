package com.example.app.auth;

import com.example.app.IntegrationTestBase;
import com.example.app.auth.mfa.SecretCipher;
import com.example.app.auth.mfa.TotpService;
import com.example.app.auth.throttle.ThrottleService;
import com.example.app.mail.AccountMailer;
import com.example.app.shared.TooManyRequestsException;
import com.example.app.tenant.Tenant;
import com.example.app.tenant.TenantRepository;
import com.example.app.user.Papel;
import com.example.app.user.Usuario;
import com.example.app.user.UsuarioRepository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Integracao ponta a ponta contra SQL Server real: autenticacao, sessoes, MFA, bloqueio, auditoria e isolamento de tenant. */
@SpringBootTest
@AutoConfigureMockMvc
class AuthIntegrationTest extends IntegrationTestBase {

    private static final String PASSWORD = "senha-forte-123";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UsuarioRepository usuarios;
    @Autowired TenantRepository tenants;
    @Autowired PasswordEncoder encoder;
    @Autowired JdbcTemplate jdbc;
    @Autowired SecretCipher cipher;
    @Autowired TotpService totp;
    @Autowired ThrottleService throttle;
    @MockitoBean AccountMailer mailer;

    // ---------- helpers ----------

    record Tokens(String access, String refresh) {
    }

    private static String email() {
        return "u" + UUID.randomUUID().toString().substring(0, 8) + "@teste.com";
    }

    private ResultActions postJson(String path, String body) throws Exception {
        return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String body(String... kv) {
        StringBuilder sb = new StringBuilder("{");
        for (int i = 0; i < kv.length; i += 2) {
            sb.append(i > 0 ? "," : "").append('"').append(kv[i]).append("\":\"").append(kv[i + 1]).append('"');
        }
        return sb.append('}').toString();
    }

    /** Cadastra e devolve o token de verificacao que seria enviado por e-mail. */
    private String register(String email) throws Exception {
        postJson("/api/v1/auth/register", body("nome", "Teste", "organizacao", "Org Teste",
                "email", email, "senha", PASSWORD))
                .andExpect(status().isAccepted());
        ArgumentCaptor<String> token = ArgumentCaptor.forClass(String.class);
        verify(mailer).sendVerification(eq(email), token.capture());
        return token.getValue();
    }

    private void verifyEmail(String token) throws Exception {
        postJson("/api/v1/auth/verify-email", body("token", token)).andExpect(status().isOk());
    }

    private String registerAndVerify(String email) throws Exception {
        verifyEmail(register(email));
        return email;
    }

    private Tokens tokensFrom(MvcResult result) throws Exception {
        JsonNode node = json.readTree(result.getResponse().getContentAsString());
        Cookie cookie = result.getResponse().getCookie("refresh_token");
        return new Tokens(node.path("accessToken").asText(null), cookie == null ? null : cookie.getValue());
    }

    private Tokens login(String email, String password) throws Exception {
        MvcResult r = postJson("/api/v1/auth/login", body("email", email, "senha", password))
                .andExpect(status().isOk()).andReturn();
        return tokensFrom(r);
    }

    private ResultActions me(String access) throws Exception {
        return mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + access));
    }

    private ResultActions refresh(String refreshToken) throws Exception {
        return mvc.perform(post("/api/v1/auth/refresh").header("X-Requested-With", "XMLHttpRequest")
                .cookie(new Cookie("refresh_token", refreshToken)));
    }

    // ---------- cadastro, verificacao de e-mail e login ----------

    @Test
    void cadastroExigeVerificacaoDeEmailAntesDoLogin() throws Exception {
        String email = email();
        String token = register(email);

        postJson("/api/v1/auth/login", body("email", email, "senha", PASSWORD))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Confirme seu e-mail antes de entrar"));

        verifyEmail(token);
        Tokens t = login(email, PASSWORD);

        me(t.access()).andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.papel").value("ADMIN"))
                .andExpect(jsonPath("$.emailVerificado").value(true))
                .andExpect(jsonPath("$.mfaAtivo").value(false))
                .andExpect(jsonPath("$.tenantId").value(org.hamcrest.Matchers.greaterThan(1)))
                .andExpect(jsonPath("$.senhaHash").doesNotExist());
        // o mesmo link nao vale duas vezes
        postJson("/api/v1/auth/verify-email", body("token", token)).andExpect(status().isBadRequest());
    }

    @Test
    void loginDevolveRefreshEmCookieHttpOnlySameSiteStrictESemVazarNoCorpo() throws Exception {
        String email = registerAndVerify(email());

        MvcResult r = postJson("/api/v1/auth/login", body("email", email, "senha", PASSWORD)).andReturn();

        String setCookie = r.getResponse().getHeader("Set-Cookie");
        assertThat(setCookie).contains("refresh_token=", "HttpOnly", "SameSite=Strict", "Path=/api/v1/auth");
        assertThat(r.getResponse().getContentAsString()).doesNotContain("refresh");
    }

    @Test
    void cadastroDuplicadoNaoRevelaExistenciaESenhaFracaOuEmailInvalidoRetorna400() throws Exception {
        String email = registerAndVerify(email());
        postJson("/api/v1/auth/register", body("nome", "X", "organizacao", "Org X",
                "email", email, "senha", PASSWORD))
                .andExpect(status().isAccepted());
        postJson("/api/v1/auth/register", body("nome", "X", "organizacao", "Org X",
                "email", "nao-e-email", "senha", "curta"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations").isNotEmpty());
    }

    @Test
    void loginInvalidoRetorna401SemVazarDetalhes() throws Exception {
        postJson("/api/v1/auth/login", body("email", email(), "senha", "qualquer"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Credenciais invalidas"));
    }

    @Test
    void rotaProtegidaSemTokenOuComTokenInvalidoRetorna401() throws Exception {
        mvc.perform(get("/api/v1/auth/me")).andExpect(status().isUnauthorized());
        me("lixo").andExpect(status().isUnauthorized());
    }

    @Test
    void respostasTemCabecalhosDeSegurancaEJsonInvalidoNaoVazaDetalhes() throws Exception {
        mvc.perform(get("/api/v1/auth/config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.registrationEnabled").value(true))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(header().string("Content-Security-Policy", containsString("frame-ancestors 'none'")))
                .andExpect(header().exists("X-Correlation-Id"));
        postJson("/api/v1/auth/login", "{quebrado")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(not(containsString("Exception"))));
    }

    // ---------- limite de tentativas ----------

    @Test
    void cincoSenhasErradasBloqueiamAContaMesmoComASenhaCorreta() throws Exception {
        String email = registerAndVerify(email());
        for (int i = 0; i < 5; i++) {
            postJson("/api/v1/auth/login", body("email", email, "senha", "errada-" + i)).andExpect(status().isUnauthorized());
        }

        postJson("/api/v1/auth/login", body("email", email, "senha", PASSWORD))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));
    }

    @Test
    void emailInexistenteTambemEBloqueadoParaNaoRevelarQuaisContasExistem() throws Exception {
        String ghost = email();
        for (int i = 0; i < 5; i++) {
            postJson("/api/v1/auth/login", body("email", ghost, "senha", "x" + i)).andExpect(status().isUnauthorized());
        }
        postJson("/api/v1/auth/login", body("email", ghost, "senha", "x")).andExpect(status().isTooManyRequests());
    }

    @Test
    void throttleServiceBloqueiaNoLimiteELiberaNoReset() {
        String key = "teste:" + UUID.randomUUID();
        throttle.hit(key, 3);
        throttle.hit(key, 3);
        throttle.assertNotBlocked(key);
        throttle.hit(key, 3);

        assertThatThrownBy(() -> throttle.assertNotBlocked(key)).isInstanceOf(TooManyRequestsException.class);
        throttle.reset(key);
        throttle.assertNotBlocked(key);
    }

    // ---------- sessao, refresh e logout ----------

    @Test
    void refreshRotacionaOTokenEReusoDoAntigoRevogaASessaoInteira() throws Exception {
        String email = registerAndVerify(email());
        Tokens first = login(email, PASSWORD);

        MvcResult renewed = refresh(first.refresh()).andExpect(status().isOk()).andReturn();
        Tokens second = tokensFrom(renewed);
        assertThat(second.refresh()).isNotEqualTo(first.refresh());
        me(second.access()).andExpect(status().isOk());

        // Reapresentar o refresh token antigo = possivel roubo: derruba a sessao inteira.
        refresh(first.refresh()).andExpect(status().isUnauthorized())
                .andExpect(header().string("Set-Cookie", containsString("Max-Age=0")));
        refresh(second.refresh()).andExpect(status().isUnauthorized());
        me(second.access()).andExpect(status().isUnauthorized());
    }

    @Test
    void refreshSemCabecalhoXRequestedWithOuSemCookieENegado() throws Exception {
        String email = registerAndVerify(email());
        Tokens t = login(email, PASSWORD);

        mvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie("refresh_token", t.refresh())))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/auth/refresh").header("X-Requested-With", "XMLHttpRequest"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void logoutInvalidaOAccessTokenNaHoraENaoDeixaRenovar() throws Exception {
        String email = registerAndVerify(email());
        Tokens t = login(email, PASSWORD);
        me(t.access()).andExpect(status().isOk());

        mvc.perform(post("/api/v1/auth/logout").header("X-Requested-With", "XMLHttpRequest")
                        .header("Authorization", "Bearer " + t.access())
                        .cookie(new Cookie("refresh_token", t.refresh())))
                .andExpect(status().isNoContent());

        me(t.access()).andExpect(status().isUnauthorized());
        refresh(t.refresh()).andExpect(status().isUnauthorized());
    }

    @Test
    void logoutAllDerrubaTodosOsDispositivos() throws Exception {
        String email = registerAndVerify(email());
        Tokens a = login(email, PASSWORD);
        Tokens b = login(email, PASSWORD);

        mvc.perform(post("/api/v1/auth/logout-all").header("Authorization", "Bearer " + a.access()))
                .andExpect(status().isNoContent());

        me(a.access()).andExpect(status().isUnauthorized());
        me(b.access()).andExpect(status().isUnauthorized());
    }

    // ---------- recuperacao e troca de senha ----------

    @Test
    void esqueciASenhaRedefineDerrubaSessoesEOLinkValeUmaVez() throws Exception {
        String email = registerAndVerify(email());
        Tokens old = login(email, PASSWORD);

        postJson("/api/v1/auth/forgot-password", body("email", email)).andExpect(status().isAccepted());
        ArgumentCaptor<String> token = ArgumentCaptor.forClass(String.class);
        verify(mailer).sendPasswordReset(eq(email), token.capture());

        postJson("/api/v1/auth/reset-password", body("token", token.getValue(), "novaSenha", "nova-senha-456"))
                .andExpect(status().isOk());

        me(old.access()).andExpect(status().isUnauthorized()); // sessoes antigas caem
        postJson("/api/v1/auth/login", body("email", email, "senha", PASSWORD)).andExpect(status().isUnauthorized());
        login(email, "nova-senha-456");
        postJson("/api/v1/auth/reset-password", body("token", token.getValue(), "novaSenha", "outra-senha-789"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void esqueciASenhaDeEmailInexistenteResponde202IgualENaoEnviaEmail() throws Exception {
        String ghost = email();
        postJson("/api/v1/auth/forgot-password", body("email", ghost))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.message").value("Se existir uma conta para este e-mail, enviamos as instrucoes."));
        verify(mailer, never()).sendPasswordReset(eq(ghost), any());
    }

    @Test
    void trocarSenhaExigeSenhaAtualEMantemSoASessaoAtual() throws Exception {
        String email = registerAndVerify(email());
        Tokens current = login(email, PASSWORD);
        Tokens other = login(email, PASSWORD);

        mvc.perform(post("/api/v1/auth/change-password").header("Authorization", "Bearer " + current.access())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("senhaAtual", "errada-errada", "novaSenha", "nova-senha-456")))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/auth/change-password").header("Authorization", "Bearer " + current.access())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("senhaAtual", PASSWORD, "novaSenha", "nova-senha-456")))
                .andExpect(status().isOk());

        me(current.access()).andExpect(status().isOk());
        me(other.access()).andExpect(status().isUnauthorized());
        login(email, "nova-senha-456");
    }

    // ---------- MFA ----------

    private byte[] secretOf(String email) {
        Usuario u = usuarios.findByEmail(email).orElseThrow();
        return cipher.decrypt(u.getMfaSegredo());
    }

    private String enableMfa(String email, Tokens t) throws Exception {
        mvc.perform(post("/api/v1/auth/mfa/setup").header("Authorization", "Bearer " + t.access())
                        .contentType(MediaType.APPLICATION_JSON).content(body("senha", PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.secret").isNotEmpty())
                .andExpect(jsonPath("$.otpauthUri").value(containsString("otpauth://totp/")));
        // codigo errado nao ativa
        mvc.perform(post("/api/v1/auth/mfa/enable").header("Authorization", "Bearer " + t.access())
                        .contentType(MediaType.APPLICATION_JSON).content(body("codigo", "000000")))
                .andExpect(status().isBadRequest());
        String code = totp.codeFor(secretOf(email), totp.stepAt(Instant.now()));
        MvcResult r = mvc.perform(post("/api/v1/auth/mfa/enable").header("Authorization", "Bearer " + t.access())
                        .contentType(MediaType.APPLICATION_JSON).content(body("codigo", code)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.codigos.length()").value(8))
                .andReturn();
        verify(mailer).sendSecurityNotice(eq(email), org.mockito.ArgumentMatchers.contains("ativada"));
        return json.readTree(r.getResponse().getContentAsString()).path("codigos").get(0).asText();
    }

    @Test
    void mfaLoginExigeSegundoFatorAceitaTotpEBloqueiaReplay() throws Exception {
        String email = registerAndVerify(email());
        enableMfa(email, login(email, PASSWORD));
        assertThat(usuarios.findByEmail(email).orElseThrow().getMfaSegredo()).doesNotContain(totp.base32(secretOf(email)));

        MvcResult step1 = postJson("/api/v1/auth/login", body("email", email, "senha", PASSWORD))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mfaRequired").value(true))
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andReturn();
        assertThat(step1.getResponse().getHeader("Set-Cookie")).isNull();
        String mfaToken = json.readTree(step1.getResponse().getContentAsString()).path("mfaToken").asText();

        postJson("/api/v1/auth/mfa/verify", body("mfaToken", mfaToken, "codigo", "000000")).andExpect(status().isUnauthorized());
        // o passo do codigo usado na ativacao nao serve de novo (replay); o do proximo passo serve
        String replay = totp.codeFor(secretOf(email), totp.stepAt(Instant.now()));
        postJson("/api/v1/auth/mfa/verify", body("mfaToken", mfaToken, "codigo", replay)).andExpect(status().isUnauthorized());
        String next = totp.codeFor(secretOf(email), totp.stepAt(Instant.now()) + 1);
        MvcResult ok = postJson("/api/v1/auth/mfa/verify", body("mfaToken", mfaToken, "codigo", next))
                .andExpect(status().isOk()).andReturn();
        me(tokensFrom(ok).access()).andExpect(status().isOk()).andExpect(jsonPath("$.mfaAtivo").value(true));
    }

    @Test
    void tokenMfaNaoAbreRotasProtegidas() throws Exception {
        String email = registerAndVerify(email());
        enableMfa(email, login(email, PASSWORD));
        String mfaToken = json.readTree(postJson("/api/v1/auth/login", body("email", email, "senha", PASSWORD))
                .andReturn().getResponse().getContentAsString()).path("mfaToken").asText();

        me(mfaToken).andExpect(status().isUnauthorized());
    }

    @Test
    void codigoDeRecuperacaoFuncionaUmaUnicaVez() throws Exception {
        String email = registerAndVerify(email());
        String recovery = enableMfa(email, login(email, PASSWORD));

        for (int attempt = 0; attempt < 2; attempt++) {
            String mfaToken = json.readTree(postJson("/api/v1/auth/login", body("email", email, "senha", PASSWORD))
                    .andReturn().getResponse().getContentAsString()).path("mfaToken").asText();
            postJson("/api/v1/auth/mfa/verify", body("mfaToken", mfaToken, "codigo", recovery))
                    .andExpect(attempt == 0 ? status().isOk() : status().isUnauthorized());
        }
    }

    @Test
    void desativarMfaExigeSenhaECodigo() throws Exception {
        String email = registerAndVerify(email());
        Tokens t = login(email, PASSWORD);
        String recovery = enableMfa(email, t);

        mvc.perform(post("/api/v1/auth/mfa/disable").header("Authorization", "Bearer " + t.access())
                        .contentType(MediaType.APPLICATION_JSON).content(body("senha", "errada-errada", "codigo", recovery)))
                // 400, nao 401: 401 faria o frontend achar que a sessao expirou e desconectar o usuario
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/auth/mfa/disable").header("Authorization", "Bearer " + t.access())
                        .contentType(MediaType.APPLICATION_JSON).content(body("senha", PASSWORD, "codigo", recovery)))
                .andExpect(status().isOk());

        Usuario u = usuarios.findByEmail(email).orElseThrow();
        assertThat(u.isMfaAtivo()).isFalse();
        assertThat(u.getMfaSegredo()).isNull();
        login(email, PASSWORD); // volta a logar so com a senha
    }

    // ---------- autorizacao, auditoria e tenant ----------

    @Test
    void areaAdminEAuditoriaSoParaAdminESoDoProprioTenant() throws Exception {
        String user = registerAndVerify(email());
        String admin = registerAndVerify(email());
        jdbc.update("UPDATE usuario SET papel = 'USER' WHERE email = ?", user);
        jdbc.update("UPDATE usuario SET papel = 'ADMIN' WHERE email = ?", admin);
        Tokens userTokens = login(user, PASSWORD);
        Tokens adminTokens = login(admin, PASSWORD);

        mvc.perform(get("/api/v1/admin/auditoria").header("Authorization", "Bearer " + userTokens.access()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Acesso negado"));
        mvc.perform(get("/api/v1/admin/auditoria").header("Authorization", "Bearer " + adminTokens.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itens[?(@.tipo=='LOGIN_SUCESSO')]").isNotEmpty())
                .andExpect(jsonPath("$.itens[?(@.tipo=='CADASTRO')]").isNotEmpty());
    }

    @Test
    void auditoriaRegistraFalhasDeLoginComEmailEIpMasSemSenha() throws Exception {
        String email = registerAndVerify(email());
        postJson("/api/v1/auth/login", body("email", email, "senha", "senha-errada-xyz")).andExpect(status().isUnauthorized());

        Integer falhas = jdbc.queryForObject(
                "SELECT COUNT(*) FROM evento_auditoria WHERE tipo = 'LOGIN_FALHA' AND resultado = 'FALHA' AND email_informado = ?",
                Integer.class, email);
        Integer vazouSenha = jdbc.queryForObject(
                "SELECT COUNT(*) FROM evento_auditoria WHERE detalhe LIKE '%senha-errada-xyz%'", Integer.class);

        assertThat(falhas).isEqualTo(1);
        assertThat(vazouSenha).isZero();
    }

    @Test
    void tenantNaoEnxergaDadosDeOutroTenantPorListagemIdOuExclusao() throws Exception {
        long tenantB = tenants.nextId();
        tenants.save(new Tenant(tenantB, "Empresa B"));
        String emailA = registerAndVerify(email());
        String emailB = email();
        Usuario b = new Usuario(tenantB, "Usuario B", emailB, encoder.encode(PASSWORD), Papel.USER);
        b.marcarEmailVerificado();
        usuarios.save(b);
        Tokens a = login(emailA, PASSWORD);
        Tokens tb = login(emailB, PASSWORD);

        MvcResult created = mvc.perform(post("/api/v1/notas").header("Authorization", "Bearer " + a.access())
                        .contentType(MediaType.APPLICATION_JSON).content(body("titulo", "Segredo da empresa A")))
                .andExpect(status().isCreated()).andReturn();
        long notaId = json.readTree(created.getResponse().getContentAsString()).path("id").asLong();
        long tenantA = usuarios.findByEmail(emailA).orElseThrow().getTenantId();
        assertThat(jdbc.queryForObject("SELECT tenant_id FROM nota WHERE id = ?", Long.class, notaId)).isEqualTo(tenantA);

        // Tenant B, usando o ID conhecido da nota do tenant A:
        mvc.perform(get("/api/v1/notas/" + notaId).header("Authorization", "Bearer " + tb.access()))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/notas/" + notaId).header("Authorization", "Bearer " + tb.access()))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/notas").header("Authorization", "Bearer " + tb.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itens.length()").value(0))
                .andExpect(jsonPath("$.total").value(0));

        // A nota continua intacta e visivel para o dono.
        mvc.perform(get("/api/v1/notas/" + notaId).header("Authorization", "Bearer " + a.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.titulo").value("Segredo da empresa A"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM nota WHERE id = ?", Integer.class, notaId)).isEqualTo(1);
    }

    @Test
    void notasSemLoginRetorna401() throws Exception {
        mvc.perform(get("/api/v1/notas")).andExpect(status().isUnauthorized());
    }

    // ---------- fase 1 da auditoria: sessao, limite de tentativas, MFA, tenant, erros ----------

    @Test
    void sessaoNaoPassaDoLimiteAbsolutoMesmoComRefresh() throws Exception {
        String email = registerAndVerify(email());
        Tokens t = login(email, PASSWORD);
        Long userId = usuarios.findByEmail(email).orElseThrow().getId();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sessao WHERE usuario_id = ? "
                + "AND expira_absoluto_em BETWEEN DATEADD(DAY, 29, SYSUTCDATETIME()) AND DATEADD(DAY, 31, SYSUTCDATETIME())",
                Integer.class, userId)).isEqualTo(1);

        // Simula uma sessao com mais de 30 dias: o refresh nao renova mais e o access token deixa de valer.
        jdbc.update("UPDATE sessao SET expira_absoluto_em = DATEADD(MINUTE, -1, SYSUTCDATETIME()) WHERE usuario_id = ?", userId);
        refresh(t.refresh()).andExpect(status().isUnauthorized());
        me(t.access()).andExpect(status().isUnauthorized());
    }

    @Test
    void loginsParalelosNaoFuramOLimiteDeTentativas() throws Exception {
        String email = registerAndVerify(email());
        int total = 20;
        var pool = java.util.concurrent.Executors.newFixedThreadPool(10);
        var start = new java.util.concurrent.CountDownLatch(1);
        var futures = new java.util.ArrayList<java.util.concurrent.Future<Integer>>();
        for (int i = 0; i < total; i++) {
            int n = i;
            futures.add(pool.submit(() -> {
                start.await();
                return postJson("/api/v1/auth/login", body("email", email, "senha", "errada-" + n))
                        .andReturn().getResponse().getStatus();
            }));
        }
        start.countDown();
        int avaliadas = 0;
        int bloqueadas = 0;
        for (var f : futures) {
            int status = f.get();
            if (status == 401) avaliadas++;
            if (status == 429) bloqueadas++;
        }
        pool.shutdown();

        // So 5 tentativas chegam a conferir a senha; as outras sao barradas antes.
        assertThat(avaliadas).isEqualTo(5);
        assertThat(bloqueadas).isEqualTo(total - 5);
    }

    /**
     * Pentest PT-A01: uma rajada de requisicoes sem login (esqueci a senha, reenviar verificacao) nao pode esgotar o
     * pool de conexoes. Antes, cada uma segurava uma conexao e pedia outra para o limite de tentativas: com o pool
     * cheio, todas esperavam 30 s e a API inteira parava.
     */
    @Test
    void rajadaDeRequisicoesSemLoginNaoEsgotaOPoolDeConexoes() throws Exception {
        String email = registerAndVerify(email());
        Tokens t = login(email, PASSWORD);
        int total = 40;
        var pool = java.util.concurrent.Executors.newFixedThreadPool(20);
        var start = new java.util.concurrent.CountDownLatch(1);
        var futures = new java.util.ArrayList<java.util.concurrent.Future<Integer>>();
        for (int i = 0; i < total; i++) {
            String path = i % 2 == 0 ? "/api/v1/auth/forgot-password" : "/api/v1/auth/resend-verification";
            String alvo = "rajada-" + i + "@exemplo.com";
            futures.add(pool.submit(() -> {
                start.await();
                return postJson(path, body("email", alvo)).andReturn().getResponse().getStatus();
            }));
        }
        long inicio = System.nanoTime();
        start.countDown();
        // Enquanto a rajada roda, outro usuario continua sendo atendido.
        me(t.access()).andExpect(status().isOk());
        long outroUsuarioMs = (System.nanoTime() - inicio) / 1_000_000;
        var statuses = new java.util.ArrayList<Integer>();
        for (var f : futures) {
            statuses.add(f.get(20, java.util.concurrent.TimeUnit.SECONDS));
        }
        long totalMs = (System.nanoTime() - inicio) / 1_000_000;
        pool.shutdown();

        assertThat(statuses).allMatch(s -> s == 202 || s == 429);
        assertThat(outroUsuarioMs).isLessThan(5_000);
        assertThat(totalMs).isLessThan(15_000);
    }

    @Test
    void configurarMfaExigeASenhaAtual() throws Exception {
        String email = registerAndVerify(email());
        Tokens t = login(email, PASSWORD);

        mvc.perform(post("/api/v1/auth/mfa/setup").header("Authorization", "Bearer " + t.access())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/auth/mfa/setup").header("Authorization", "Bearer " + t.access())
                        .contentType(MediaType.APPLICATION_JSON).content(body("senha", "errada-errada")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Senha incorreta"));
        assertThat(usuarios.findByEmail(email).orElseThrow().getMfaSegredo()).isNull();
    }

    @Test
    void organizacaoSuspensaPerdeAcessoNaHora() throws Exception {
        String email = registerAndVerify(email());
        Tokens t = login(email, PASSWORD);
        long tenantId = usuarios.findByEmail(email).orElseThrow().getTenantId();

        jdbc.update("UPDATE tenant SET ativo = 0 WHERE id = ?", tenantId);

        me(t.access()).andExpect(status().isUnauthorized());
        refresh(t.refresh()).andExpect(status().isUnauthorized());
        postJson("/api/v1/auth/login", body("email", email, "senha", PASSWORD))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.message").value(containsString("suspenso")));

        jdbc.update("UPDATE tenant SET ativo = 1 WHERE id = ?", tenantId);
        login(email, PASSWORD);
    }

    @Test
    void usuarioDesativadoPerdeAcessoNaHora() throws Exception {
        String email = registerAndVerify(email());
        Tokens t = login(email, PASSWORD);
        jdbc.update("UPDATE usuario SET ativo = 0 WHERE email = ?", email);
        me(t.access()).andExpect(status().isUnauthorized());
    }

    @Test
    void adminRebaixadoPerdeOAcessoDeAdminNaHora() throws Exception {
        String email = registerAndVerify(email()); // quem cria a organizacao e ADMIN
        Tokens t = login(email, PASSWORD);
        mvc.perform(get("/api/v1/admin/auditoria").header("Authorization", "Bearer " + t.access()))
                .andExpect(status().isOk());

        jdbc.update("UPDATE usuario SET papel = 'USER' WHERE email = ?", email);
        // O token antigo (papel ADMIN) deixa de valer; o renovado sai com o papel novo.
        mvc.perform(get("/api/v1/admin/auditoria").header("Authorization", "Bearer " + t.access()))
                .andExpect(status().isUnauthorized());
        String novoAccess = com.jayway.jsonpath.JsonPath.read(
                refresh(t.refresh()).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),
                "$.accessToken");
        mvc.perform(get("/api/v1/admin/auditoria").header("Authorization", "Bearer " + novoAccess))
                .andExpect(status().isForbidden());
        me(novoAccess).andExpect(status().isOk());
    }

    @Test
    void senhaComMaisDe72BytesRetorna400EmVezDe500() throws Exception {
        String senhaAcentuada = "ç".repeat(40); // 40 caracteres, 80 bytes em UTF-8
        postJson("/api/v1/auth/register", body("nome", "X", "organizacao", "Org X", "email", email(), "senha", senhaAcentuada))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations[0].field").value("senha"));
    }

    @Test
    void errosDoClienteNaoViram500() throws Exception {
        Tokens t = login(registerAndVerify(email()), PASSWORD);
        String auth = "Bearer " + t.access();

        mvc.perform(get("/api/v1/rota-que-nao-existe").header("Authorization", auth))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.message").value("Recurso nao encontrado"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/notas")
                        .header("Authorization", auth))
                .andExpect(status().isMethodNotAllowed());
        mvc.perform(get("/api/v1/notas/abc").header("Authorization", auth))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/notas").header("Authorization", auth)
                        .contentType(MediaType.TEXT_PLAIN).content("x"))
                .andExpect(status().isUnsupportedMediaType());
    }
}
