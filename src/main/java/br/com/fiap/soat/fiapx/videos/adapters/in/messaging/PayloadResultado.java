package br.com.fiap.soat.fiapx.videos.adapters.in.messaging;

import br.com.fiap.soat.fiapx.videos.application.mensageria.MensagemEnvelope;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Lê o payload de um evento do Processador. Campo desconhecido é aceito (leitor tolerante); payload fora do
 * contrato lança exceção, para a mensagem voltar e acabar na DLQ (eventos.md, seção 7.2).
 */
final class PayloadResultado {

    private PayloadResultado() {
    }

    static <T> T ler(ObjectMapper objectMapper, MensagemEnvelope envelope, Class<T> tipo) {
        try {
            return objectMapper.treeToValue(envelope.payload(), tipo);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Payload inválido de " + envelope.type(), e);
        }
    }

    static void exigir(boolean valido, String campo) {
        if (!valido) {
            throw new IllegalArgumentException("Campo ausente ou inválido no payload: " + campo);
        }
    }
}
