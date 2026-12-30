# Política de segurança

## Como relatar uma vulnerabilidade
Não abra issue pública. Use **Security > Report a vulnerability** neste repositório (aviso privado do GitHub) ou escreva para o responsável pelo produto. Inclua o passo a passo para reproduzir e o impacto esperado.

## O que esperar
- Confirmação de recebimento em até 3 dias úteis.
- Correção priorizada pela gravidade (crítica e alta antes de qualquer outra entrega).
- Crédito a quem relatou, se desejar.

## Versões com correção
Só a branch `main` recebe correções. Produtos criados a partir desta casca devem acompanhar as atualizações de segurança dela (Dependabot, Trivy e `npm audit` no CI).

## Controles da casca
Veja `docs/ESTADO-ATUAL.md` (matriz de controles) e `docs/product/launch-checklist.md` (o que configurar antes de produção).
