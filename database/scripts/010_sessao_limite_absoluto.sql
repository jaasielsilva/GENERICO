-- 010_sessao_limite_absoluto.sql
-- Tempo de vida maximo da sessao: o refresh renova a sessao, mas nunca alem de expira_absoluto_em.
-- Sessoes que ja existem ganham 30 dias a partir da aplicacao deste script.
-- Rollback: ALTER TABLE dbo.sessao DROP COLUMN expira_absoluto_em;

ALTER TABLE dbo.sessao ADD expira_absoluto_em DATETIME2(3) NOT NULL
    CONSTRAINT df_sessao_expira_absoluto DEFAULT DATEADD(DAY, 30, SYSUTCDATETIME());
ALTER TABLE dbo.sessao DROP CONSTRAINT df_sessao_expira_absoluto;
