package br.com.fiap.soat.fiapx.videos.domain.exception;

/** Vira 400 {@code FORMATO_NAO_SUPORTADO} na API. */
public class FormatoNaoSuportadoException extends RuntimeException {

    public FormatoNaoSuportadoException(String message) {
        super(message);
    }
}
