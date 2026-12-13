package br.com.fiap.soat.fiapx.videos.domain.video;

import java.time.Instant;
import java.util.UUID;

/**
 * Quem causou uma transição e quando.
 *
 * @param correlationId da requisição ou da mensagem
 * @param messageId     da mensagem que causou a transição; nulo numa requisição ou no relógio
 * @param ocorridoEm    relógio do serviço
 */
public record Origem(String correlationId, UUID messageId, Instant ocorridoEm) {
}
