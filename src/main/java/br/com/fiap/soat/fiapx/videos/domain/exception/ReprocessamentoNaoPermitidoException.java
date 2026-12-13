package br.com.fiap.soat.fiapx.videos.domain.exception;

/** Vira 409 {@code REPROCESSAMENTO_NAO_PERMITIDO} na API. */
public class ReprocessamentoNaoPermitidoException extends RegraNegocioException {

    public ReprocessamentoNaoPermitidoException(String message) {
        super("REPROCESSAMENTO_NAO_PERMITIDO", message);
    }
}
