-- 011_parkingpro_core.sql
-- Nucleo do ParkingPro: empresas (estacionamentos), clientes (mensalistas), vagas, mensalidades e pagamentos.
-- Todas as tabelas sao de negocio: tenant_id NOT NULL + FK + indice com tenant_id na frente.
-- Rollback: DROP TABLE dbo.pagamento; DROP TABLE dbo.mensalidade; DROP TABLE dbo.vaga; DROP TABLE dbo.cliente; DROP TABLE dbo.empresa;

CREATE TABLE dbo.empresa (
    id        BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT pk_empresa PRIMARY KEY,
    tenant_id BIGINT               NOT NULL CONSTRAINT fk_empresa_tenant REFERENCES dbo.tenant (id),
    nome      NVARCHAR(150)        NOT NULL,
    cnpj      VARCHAR(14)          NULL,
    ativa     BIT                  NOT NULL CONSTRAINT df_empresa_ativa DEFAULT 1,
    criado_em DATETIME2(3)         NOT NULL CONSTRAINT df_empresa_criado DEFAULT SYSUTCDATETIME(),
    CONSTRAINT uq_empresa_nome UNIQUE (tenant_id, nome)
);

CREATE TABLE dbo.cliente (
    id                BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT pk_cliente PRIMARY KEY,
    tenant_id         BIGINT               NOT NULL CONSTRAINT fk_cliente_tenant REFERENCES dbo.tenant (id),
    empresa_id        BIGINT               NOT NULL CONSTRAINT fk_cliente_empresa REFERENCES dbo.empresa (id),
    nome              NVARCHAR(150)        NOT NULL,
    documento         VARCHAR(14)          NOT NULL,
    placa             VARCHAR(8)           NULL,
    telefone          VARCHAR(20)          NULL,
    valor_mensalidade DECIMAL(12,2)        NOT NULL,
    dia_vencimento    INT                  NOT NULL,
    ativo             BIT                  NOT NULL CONSTRAINT df_cliente_ativo DEFAULT 1,
    criado_em         DATETIME2(3)         NOT NULL CONSTRAINT df_cliente_criado DEFAULT SYSUTCDATETIME(),
    CONSTRAINT uq_cliente_documento UNIQUE (tenant_id, documento),
    CONSTRAINT ck_cliente_valor CHECK (valor_mensalidade > 0),
    CONSTRAINT ck_cliente_dia CHECK (dia_vencimento BETWEEN 1 AND 28)
);
CREATE INDEX ix_cliente_empresa ON dbo.cliente (tenant_id, empresa_id, nome);

CREATE TABLE dbo.vaga (
    id         BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT pk_vaga PRIMARY KEY,
    tenant_id  BIGINT               NOT NULL CONSTRAINT fk_vaga_tenant REFERENCES dbo.tenant (id),
    empresa_id BIGINT               NOT NULL CONSTRAINT fk_vaga_empresa REFERENCES dbo.empresa (id),
    codigo     VARCHAR(20)          NOT NULL,
    status     VARCHAR(12)          NOT NULL CONSTRAINT df_vaga_status DEFAULT 'LIVRE',
    cliente_id BIGINT               NULL CONSTRAINT fk_vaga_cliente REFERENCES dbo.cliente (id),
    CONSTRAINT uq_vaga_codigo UNIQUE (tenant_id, empresa_id, codigo),
    CONSTRAINT ck_vaga_status CHECK (status IN ('LIVRE', 'OCUPADA', 'RESERVADA'))
);
CREATE INDEX ix_vaga_empresa ON dbo.vaga (tenant_id, empresa_id, status);

CREATE TABLE dbo.mensalidade (
    id          BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT pk_mensalidade PRIMARY KEY,
    tenant_id   BIGINT               NOT NULL CONSTRAINT fk_mensalidade_tenant REFERENCES dbo.tenant (id),
    empresa_id  BIGINT               NOT NULL CONSTRAINT fk_mensalidade_empresa REFERENCES dbo.empresa (id),
    cliente_id  BIGINT               NOT NULL CONSTRAINT fk_mensalidade_cliente REFERENCES dbo.cliente (id),
    competencia DATE                 NOT NULL,
    valor       DECIMAL(12,2)        NOT NULL,
    vencimento  DATE                 NOT NULL,
    status      VARCHAR(12)          NOT NULL CONSTRAINT df_mensalidade_status DEFAULT 'ABERTA',
    pago_em     DATETIME2(3)         NULL,
    versao      BIGINT               NOT NULL CONSTRAINT df_mensalidade_versao DEFAULT 0,
    criado_em   DATETIME2(3)         NOT NULL CONSTRAINT df_mensalidade_criado DEFAULT SYSUTCDATETIME(),
    CONSTRAINT uq_mensalidade_competencia UNIQUE (tenant_id, cliente_id, competencia),
    CONSTRAINT ck_mensalidade_status CHECK (status IN ('ABERTA', 'PAGA', 'CANCELADA')),
    CONSTRAINT ck_mensalidade_valor CHECK (valor > 0)
);
CREATE INDEX ix_mensalidade_competencia ON dbo.mensalidade (tenant_id, competencia, status);

CREATE TABLE dbo.pagamento (
    id                   BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT pk_pagamento PRIMARY KEY,
    tenant_id            BIGINT               NOT NULL CONSTRAINT fk_pagamento_tenant REFERENCES dbo.tenant (id),
    empresa_id           BIGINT               NULL CONSTRAINT fk_pagamento_empresa REFERENCES dbo.empresa (id),
    cliente_id           BIGINT               NULL CONSTRAINT fk_pagamento_cliente REFERENCES dbo.cliente (id),
    mensalidade_id       BIGINT               NULL CONSTRAINT fk_pagamento_mensalidade REFERENCES dbo.mensalidade (id),
    valor                DECIMAL(12,2)        NOT NULL,
    pago_em              DATETIME2(3)         NOT NULL,
    origem               VARCHAR(10)          NOT NULL,
    status               VARCHAR(16)          NOT NULL,
    documento_informado  VARCHAR(14)          NULL,
    observacao           NVARCHAR(200)        NULL,
    criado_por           BIGINT               NOT NULL,
    criado_em            DATETIME2(3)         NOT NULL CONSTRAINT df_pagamento_criado DEFAULT SYSUTCDATETIME(),
    CONSTRAINT ck_pagamento_origem CHECK (origem IN ('MANUAL', 'PLANILHA')),
    CONSTRAINT ck_pagamento_status CHECK (status IN ('CONFIRMADO', 'EM_CONFERENCIA', 'REJEITADO')),
    CONSTRAINT ck_pagamento_valor CHECK (valor > 0)
);
CREATE INDEX ix_pagamento_data ON dbo.pagamento (tenant_id, pago_em DESC);
CREATE INDEX ix_pagamento_status ON dbo.pagamento (tenant_id, status);
CREATE INDEX ix_pagamento_mensalidade ON dbo.pagamento (tenant_id, mensalidade_id);
