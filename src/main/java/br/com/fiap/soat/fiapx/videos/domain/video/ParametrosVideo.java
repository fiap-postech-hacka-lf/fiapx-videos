package br.com.fiap.soat.fiapx.videos.domain.video;

import java.time.Duration;

/**
 * Prazos e limites (estados-do-video.md, seções 2 e 6). Os valores vêm da configuração.
 *
 * @param retencao               quanto duram o arquivo original e o pacote de frames
 * @param prazoUpload            máximo em AGUARDANDO_UPLOAD
 * @param prazoFila              máximo em NA_FILA
 * @param prazoProcessamento     máximo em PROCESSANDO
 * @param limiteEmAndamento      vídeos em andamento por usuário (RP09)
 * @param validadeMinimaOriginal quanto o original ainda precisa durar para aceitar um reprocessamento
 */
public record ParametrosVideo(
        Duration retencao,
        Duration prazoUpload,
        Duration prazoFila,
        Duration prazoProcessamento,
        int limiteEmAndamento,
        Duration validadeMinimaOriginal) {
}
