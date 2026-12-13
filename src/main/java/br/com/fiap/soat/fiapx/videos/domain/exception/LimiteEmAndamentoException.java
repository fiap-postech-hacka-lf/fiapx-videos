package br.com.fiap.soat.fiapx.videos.domain.exception;

/** Vira 409 {@code LIMITE_EM_ANDAMENTO} na API. */
public class LimiteEmAndamentoException extends RegraNegocioException {

    public LimiteEmAndamentoException(String message) {
        super("LIMITE_EM_ANDAMENTO", message);
    }
}
