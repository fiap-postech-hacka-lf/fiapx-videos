package br.com.fiap.soat.fiapx.videos.domain.video;

import java.time.Instant;
import java.util.UUID;

/**
 * Linha do histórico de status.
 *
 * @param de         nulo na criação
 * @param codigoErro só quando {@code para} é FALHOU
 * @param messageId  da mensagem que causou a transição, quando houver
 */
public record MudancaStatus(
        StatusVideo de,
        StatusVideo para,
        MotivoMudanca motivo,
        CodigoErro codigoErro,
        int tentativa,
        String correlationId,
        UUID messageId,
        Instant ocorridoEm) {
}
