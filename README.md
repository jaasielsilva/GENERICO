# Casca genérica de produto

Template para iniciar um produto com **Spring Boot 4.2, Java 21, SQL Server, Angular 22 e Angular Material**. Inclui autenticação com MFA, sessões seguras, isolamento por tenant, auditoria, Docker e CI.

## Início rápido

1. Copie `.env.example` para `.env`.
2. Gere segredos próprios e substitua `JWT_SECRET`, `MFA_ENCRYPTION_KEY`, `DB_PASSWORD` e `APP_DB_PASSWORD`. A API recusa o segredo JWT de exemplo.
3. Inicie os serviços:

   ```bash
   docker compose up --build
   ```

4. Acesse a aplicação em <http://localhost:3000>. A caixa de e-mail local fica em <http://localhost:8025>.

O cadastro está **desabilitado por padrão**. Para habilitá-lo, defina `REGISTRATION_ENABLED=true` no `.env` antes de iniciar. Cada novo cadastro cria um tenant; a primeira conta desse tenant recebe papel `ADMIN`. O servidor define o papel e o tenant. O e-mail é único globalmente, e a resposta para um e-mail já cadastrado é genérica.

As portas publicadas pelo Docker ficam limitadas a `127.0.0.1`. Esse ambiente é para desenvolvimento local.

## Criar um produto

```powershell
bash scripts/init-project.sh --package br.com.minhaempresa.produto --artifact produto --nome "Meu Produto"
# Windows: .\scripts\init-project.ps1 -Package br.com.minhaempresa.produto -ArtifactId produto -Nome "Meu Produto"
```

Depois, atualize a seção Produto em `CLAUDE.md` e preencha `docs/product/PRD.md`.

## Produção num servidor (VPS)

1. No servidor, clone o projeto, copie `.env.example` para `.env` e preencha tudo, inclusive `APP_BASE_URL` (o endereço HTTPS público), o SMTP (`SMTP_HOST`, `SMTP_USER`, `SMTP_PASSWORD`, `MAIL_FROM`) e senhas novas.
2. Coloque o certificado em `infrastructure/https/certs/` (`fullchain.pem` e `privkey.pem`, por exemplo do Let's Encrypt).
3. Suba: `docker compose -f docker-compose.prod.yml up -d --build`.

Só o nginx publica portas (80 redireciona para 443). Banco e API ficam na rede interna do Docker. A API roda no perfil `prod`, e o nginx e a API rodam sem root, com sistema de arquivos somente leitura. As métricas do Prometheus ficam em `http://backend:8081/actuator/prometheus`, só na rede interna. Para backup, agende `scripts/backup-db.sh` no cron e copie a pasta `backups/` para fora do servidor. Atrás de um balanceador ou CDN, configure `set_real_ip_from` no `frontend/nginx/https.conf` (instruções no arquivo).

## Verificações de desenvolvimento

```bash
cd backend && ./mvnw verify
cd frontend && npx ng lint && npm run format:check
cd frontend && npx ng test --watch=false
cd frontend && npx ng build
```

Os testes de integração do backend precisam de Docker e executam contra SQL Server.

O CI também procura segredos no histórico (Gitleaks, exceções em `.gitleaks.toml`), roda análise estática (Semgrep), varre o JAR e as imagens (Trivy) e guarda o SBOM (CycloneDX) do backend e do frontend. Para barrar segredo antes do commit na sua máquina: `pre-commit install` (configuração em `.pre-commit-config.yaml`).

## Documentação

- [Estado atual, controles e limitações](docs/ESTADO-ATUAL.md)
- [Checklist para lançamento](docs/product/launch-checklist.md)
- [Scripts e migrações do banco](database/README.md)
- [Decisões de arquitetura](docs/adr)

Antes de produção, configure HTTPS com certificado válido, segredos em cofre, SMTP, backup e monitoramento conforme o checklist.
