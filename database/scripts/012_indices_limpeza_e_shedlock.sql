-- 012_indices_limpeza_e_shedlock.sql
-- Indices para a limpeza diaria (HousekeepingJob apaga por data de expiracao) e a tabela do ShedLock, que garante
-- que so UMA instancia da API roda cada tarefa agendada (com varias instancias, todas rodariam ao mesmo tempo).
-- Rollback: DROP TABLE dbo.shedlock; DROP INDEX ix_refresh_token_expira ON dbo.refresh_token;
--           DROP INDEX ix_sessao_expira ON dbo.sessao; DROP INDEX ix_token_acao_expira ON dbo.token_acao;
--           DROP INDEX ix_login_tentativa_janela ON dbo.login_tentativa;

CREATE INDEX ix_refresh_token_expira ON dbo.refresh_token (expira_em);
CREATE INDEX ix_sessao_expira ON dbo.sessao (expira_em);
CREATE INDEX ix_token_acao_expira ON dbo.token_acao (expira_em);
CREATE INDEX ix_login_tentativa_janela ON dbo.login_tentativa (janela_inicio);

CREATE TABLE dbo.shedlock (
    name       VARCHAR(64)  NOT NULL CONSTRAINT pk_shedlock PRIMARY KEY,
    lock_until DATETIME2(3) NOT NULL,
    locked_at  DATETIME2(3) NOT NULL,
    locked_by  VARCHAR(255) NOT NULL
);
