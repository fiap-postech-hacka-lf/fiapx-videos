package br.com.fiap.soat.fiapx.videos.domain.video;

/** Evento que a transição pede para gravar no outbox, na mesma transação. */
public enum EventoAPublicar {
    VIDEO_PRONTO_PARA_PROCESSAR,
    VIDEO_FALHOU
}
