package br.com.fiap.soat.fiapx.videos.domain.exception;

/** Vira 413 {@code TAMANHO_EXCEDIDO} na API. */
public class TamanhoExcedidoException extends RuntimeException {

    public TamanhoExcedidoException(String message) {
        super(message);
    }
}
