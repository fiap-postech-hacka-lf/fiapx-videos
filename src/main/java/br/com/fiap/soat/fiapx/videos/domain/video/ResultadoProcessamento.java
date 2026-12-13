package br.com.fiap.soat.fiapx.videos.domain.video;

import java.math.BigDecimal;

/** Dados do ProcessamentoConcluido que ficam no vídeo. */
public record ResultadoProcessamento(String chaveZip, int qtdFrames, BigDecimal duracaoSegundos,
                                     long tamanhoZipBytes) {
}
