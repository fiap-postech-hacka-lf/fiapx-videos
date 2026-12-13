package br.com.fiap.soat.fiapx.videos.domain.exception;

/** Vira 410 {@code ARQUIVO_EXPIRADO} na API. */
public class ArquivoExpiradoException extends RuntimeException {

    public ArquivoExpiradoException(String message) {
        super(message);
    }
}
