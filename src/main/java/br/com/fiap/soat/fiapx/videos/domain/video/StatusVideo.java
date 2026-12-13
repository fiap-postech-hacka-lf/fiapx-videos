package br.com.fiap.soat.fiapx.videos.domain.video;

/** Status do vídeo (máquina de estados do fiapx-arquitetura, estados-do-video.md). */
public enum StatusVideo {
    AGUARDANDO_UPLOAD,
    NA_FILA,
    PROCESSANDO,
    CONCLUIDO,
    FALHOU,
    EXPIRADO;

    /** Conta para o limite de vídeos em andamento por usuário (RP09). */
    public boolean emAndamento() {
        return this == AGUARDANDO_UPLOAD || this == NA_FILA || this == PROCESSANDO;
    }

    /** Sem saída. FALHOU fica de fora: o dono ainda pode reprocessar. */
    public boolean terminal() {
        return this == CONCLUIDO || this == EXPIRADO;
    }
}
