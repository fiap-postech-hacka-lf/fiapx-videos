-- Videos e historico de status (fiapx-arquitetura, modelo-de-dados.md, secao 2.1).
-- As restricoes repetem a maquina de estados: um bug no dominio vira erro no banco, e nao um dado invalido.

CREATE TABLE videos (
    id                UUID         PRIMARY KEY,
    usuario_id        VARCHAR(64)  NOT NULL,
    nome_arquivo      VARCHAR(255) NOT NULL,
    formato           VARCHAR(10)  NOT NULL,
    tamanho_bytes     BIGINT       NOT NULL,
    chave_video       VARCHAR(512) NOT NULL,
    chave_zip         VARCHAR(512),
    status            VARCHAR(30)  NOT NULL,
    codigo_erro       VARCHAR(40),
    tentativa         INT          NOT NULL DEFAULT 1,
    qtd_frames        INT,
    duracao_segundos  NUMERIC(8,2),
    tamanho_zip_bytes BIGINT,
    correlation_id    VARCHAR(100) NOT NULL,
    criado_em         TIMESTAMPTZ  NOT NULL,
    atualizado_em     TIMESTAMPTZ  NOT NULL,
    concluido_em      TIMESTAMPTZ,
    version           BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT uk_videos_chave_video UNIQUE (chave_video),
    CONSTRAINT ck_videos_status    CHECK (status IN ('AGUARDANDO_UPLOAD','NA_FILA','PROCESSANDO','CONCLUIDO','FALHOU','EXPIRADO')),
    CONSTRAINT ck_videos_formato   CHECK (formato IN ('mp4','mov','avi','mkv','webm')),
    CONSTRAINT ck_videos_tamanho   CHECK (tamanho_bytes BETWEEN 1 AND 524288000),
    CONSTRAINT ck_videos_tentativa CHECK (tentativa >= 1),
    CONSTRAINT ck_videos_erro      CHECK ((status = 'FALHOU') = (codigo_erro IS NOT NULL)),
    CONSTRAINT ck_videos_concluido CHECK (status <> 'CONCLUIDO'
                                          OR (chave_zip IS NOT NULL AND qtd_frames IS NOT NULL AND concluido_em IS NOT NULL))
);

-- "Meus videos": lista paginada e total do dono
CREATE INDEX ix_videos_usuario_criado ON videos (usuario_id, criado_em DESC, id DESC);
-- Limite de videos em andamento por usuario (RP09)
CREATE INDEX ix_videos_usuario_em_andamento ON videos (usuario_id)
    WHERE status IN ('AGUARDANDO_UPLOAD','NA_FILA','PROCESSANDO');
-- Reconciliacao
CREATE INDEX ix_videos_status_atualizado ON videos (status, atualizado_em)
    WHERE status IN ('AGUARDANDO_UPLOAD','NA_FILA','PROCESSANDO');

CREATE TABLE historico_status_video (
    id              BIGSERIAL    PRIMARY KEY,
    video_id        UUID         NOT NULL REFERENCES videos (id),
    de              VARCHAR(30),
    para            VARCHAR(30)  NOT NULL,
    motivo          VARCHAR(60)  NOT NULL,
    codigo_erro     VARCHAR(40),
    tentativa       INT          NOT NULL,
    correlation_id  VARCHAR(100) NOT NULL,
    message_id      UUID,
    ocorrido_em     TIMESTAMPTZ  NOT NULL
);
CREATE INDEX ix_historico_video ON historico_status_video (video_id, id);
