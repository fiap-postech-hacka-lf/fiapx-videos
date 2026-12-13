package br.com.fiap.soat.fiapx.videos.domain.video;

import java.util.Optional;

/** O que um gatilho fez com o vídeo. */
public sealed interface ResultadoTransicao {

    /** O vídeo mudou: gravar o histórico e, se houver, o evento. */
    record Aplicada(MudancaStatus mudanca, Optional<EventoAPublicar> evento) implements ResultadoTransicao {
    }

    /** Nada mudou. */
    record Ignorada(MotivoIgnorado motivo) implements ResultadoTransicao {
    }
}
