# PRD — ParkingPro: Gestão Inteligente de Estacionamentos

## 1. Problema
O gestor tem várias empresas (estacionamentos) e controla mensalistas em planilha. Hoje confere pagamento um a um e dá baixa à mão. As saídas são pagas por outros meios e não interessam ao sistema.

## 2. Público e usuários
| Perfil | O que precisa fazer | Papel |
|---|---|---|
| Gestor | Cadastrar empresas, clientes e vagas; gerar mensalidades; ver o painel | ADMIN |
| Operador | Importar a planilha, conferir pendências, dar baixa manual, atualizar vagas | USER |

## 3. Objetivo e métrica de sucesso
- Reconhecer e dar baixa automática nos pagamentos da planilha.
- Métrica: % de linhas da planilha baixadas sem intervenção (meta inicial: > 80%) e tempo de fechamento do mês.

## 4. Escopo do MVP (esta casca)
**Entra:** empresas, clientes (mensalistas), mensalidades do mês, pagamentos com **importação de planilha CSV e baixa automática**, fila de conferência, mapa de vagas, dashboard (vagas, recebido no mês, reconciliação, últimos pagamentos, resumo por empresa), relatórios em CSV, auditoria das baixas.
**Fica de fora (de propósito):** saídas/contas a pagar, integração bancária/Pix/boleto, cobrança por e-mail/WhatsApp, pagamentos parciais automáticos, importação de XLSX (usar CSV).

## 5. Fluxos principais
1. Admin cadastra empresas, vagas e clientes (documento, valor, dia de vencimento).
2. Admin gera as mensalidades do mês.
3. Operador importa a planilha → sistema baixa o que reconhece e lista o resto em conferência → operador confirma ou rejeita.
4. Gestor acompanha o painel e exporta os relatórios.

## 6. Regras de negócio
- O pagamento é reconhecido por **documento + valor igual** a uma mensalidade em aberto (mais antiga primeiro). Qualquer divergência vai para conferência humana (ADR 0005).
- Reenviar a mesma planilha não duplica baixas.
- Cliente inativo não recebe baixa automática.
- Vencimento: dia 1–28 do mês de competência.

## 7. Dados principais
`empresa` 1—N `cliente` 1—N `mensalidade` 1—N `pagamento`; `vaga` por empresa. Dados pessoais (LGPD): nome, CPF/CNPJ, placa e telefone do cliente — acesso só dentro do tenant; auditoria não grava esses dados.

## 8. Requisitos não funcionais
- Volume: centenas de clientes e milhares de pagamentos/ano por tenant; planilha até 5.000 linhas.
- Multi-tenant: sim (ADR 0001/0003) — cada conta é isolada.
- Auditoria: baixas e conferências em `evento_auditoria`.

## 9. Integrações externas
Nenhuma no MVP (e-mail via SMTP herdado da casca).

## 10. Riscos e perguntas em aberto
- A planilha do cliente traz o CPF/CNPJ do pagador? Se vier só o nome, é preciso um critério adicional.
- Pagamento de um terceiro (outro CPF) cai em conferência.
- Definir política de retenção dos dados de clientes inativos (LGPD).
