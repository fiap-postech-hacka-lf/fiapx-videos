package br.com.fiap.soat.fiapx.videos.domain.video;

import br.com.fiap.soat.fiapx.videos.domain.exception.TamanhoExcedidoException;

/** Tamanho do arquivo original, de 1 byte a 500 MB (RP01). */
public record TamanhoArquivo(long bytes) {

    public static final long MAXIMO = 524_288_000L;

    public TamanhoArquivo {
        if (bytes < 1) {
            throw new IllegalArgumentException("Tamanho do arquivo deve ser maior que zero");
        }
        if (bytes > MAXIMO) {
            throw new TamanhoExcedidoException("O tamanho máximo é 500 MB (" + MAXIMO + " bytes).");
        }
    }
}
