## O que muda

Antes:

Depois:

## Checklist
- [ ] Testes novos para a regra de negócio, incluindo os negativos (sem permissão, entrada inválida, **outro tenant**)
- [ ] Tabela de negócio nova: `tenant_id` + FK + índice, entidade estende `TenantScopedEntity`, teste de isolamento
- [ ] Mudou o banco: script novo em `database/scripts/` (nunca editar um publicado) e `database/post/grants.sql` se precisar
- [ ] Nenhum segredo, token ou dado pessoal em código, log ou commit
- [ ] Erros saem como `ApiError`; nada de stack trace ou SQL na resposta
- [ ] Decisão de arquitetura? ADR em `docs/adr/`. Mudou o estado? `docs/ESTADO-ATUAL.md`
- [ ] `./mvnw verify`, `npx ng lint`, `npx ng test` e `npx ng build` passando
