package br.com.fiap.soat.fiapx.videos.domain.exception;

/** Vira 409 {@code ESTADO_INVALIDO} na API. */
public class EstadoInvalidoException extends RegraNegocioException {

    public EstadoInvalidoException(String message) {
        super("ESTADO_INVALIDO", message);
    }
}
