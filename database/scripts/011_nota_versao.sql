-- 011_nota_versao.sql
-- MODULO DE EXEMPLO: coluna de lock otimista (@Version). Padrao para tabelas de negocio editaveis:
-- duas edicoes simultaneas da mesma linha fazem a segunda falhar (HTTP 409) em vez de sobrescrever.
-- Rollback: ALTER TABLE dbo.nota DROP CONSTRAINT df_nota_versao; ALTER TABLE dbo.nota DROP COLUMN versao;

ALTER TABLE dbo.nota ADD versao BIGINT NOT NULL CONSTRAINT df_nota_versao DEFAULT 0;
