package br.com.fiap.soat.fiapx.videos.domain.video;

/** Códigos de falha do processamento (estados-do-video.md, seção 5.1). */
public enum CodigoErro {
    VIDEO_INVALIDO(true),
    FORMATO_NAO_SUPORTADO(false),
    DURACAO_EXCEDIDA(false),
    SEM_FRAMES(true),
    ARQUIVO_EXPIRADO(false),
    TEMPO_ESGOTADO(true),
    ERRO_INTERNO(true);

    private final boolean reprocessavel;

    CodigoErro(boolean reprocessavel) {
        this.reprocessavel = reprocessavel;
    }

    /** HS-10: bloqueia só a violação de regra e o arquivo que não volta. */
    public boolean reprocessavel() {
        return reprocessavel;
    }
}
