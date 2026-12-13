package br.com.fiap.soat.fiapx.videos.domain.video;

/** Gatilho gravado no histórico, com o nome que a API devolve em {@code motivo}. */
public enum MotivoMudanca {
    UPLOAD_SOLICITADO("UploadSolicitado"),
    UPLOAD_CONCLUIDO("UploadConcluido"),
    PROCESSAMENTO_INICIADO("ProcessamentoIniciado"),
    PROCESSAMENTO_CONCLUIDO("ProcessamentoConcluido"),
    PROCESSAMENTO_FALHOU("ProcessamentoFalhou"),
    PROCESSAMENTO_EXPIRADO("ProcessamentoExpirado"),
    UPLOAD_EXPIRADO("UploadExpirado"),
    REPROCESSAMENTO_SOLICITADO("ReprocessamentoSolicitado");

    private final String nome;

    MotivoMudanca(String nome) {
        this.nome = nome;
    }

    public String nome() {
        return nome;
    }

    public static MotivoMudanca deNome(String nome) {
        for (MotivoMudanca motivo : values()) {
            if (motivo.nome.equals(nome)) {
                return motivo;
            }
        }
        throw new IllegalArgumentException("Motivo de mudança desconhecido: " + nome);
    }
}
