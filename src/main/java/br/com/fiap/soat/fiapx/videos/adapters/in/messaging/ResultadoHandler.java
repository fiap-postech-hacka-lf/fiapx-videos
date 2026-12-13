package br.com.fiap.soat.fiapx.videos.adapters.in.messaging;

import br.com.fiap.soat.fiapx.videos.application.mensageria.MensagemEnvelope;
import br.com.fiap.soat.fiapx.videos.application.mensageria.MensagemHandler;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.UUID;

/**
 * Parte comum dos eventos do Processador: lê o payload e confere o vídeo e a tentativa. Campo desconhecido é
 * aceito (leitor tolerante); payload fora do contrato lança exceção, para a mensagem voltar e acabar na DLQ
 * (eventos.md, seção 7.2).
 */
abstract class ResultadoHandler<T extends ResultadoHandler.Payload> implements MensagemHandler {

    /** O que todo evento de resultado carrega. */
    interface Payload {

        UUID videoId();

        Integer tentativa();
    }

    private final String tipo;
    private final Class<T> classe;
    private final ObjectMapper objectMapper;

    ResultadoHandler(String tipo, Class<T> classe, ObjectMapper objectMapper) {
        this.tipo = tipo;
        this.classe = classe;
        this.objectMapper = objectMapper;
    }

    @Override
    public String tipo() {
        return tipo;
    }

    @Override
    public void processar(MensagemEnvelope envelope) {
        T payload = ler(envelope);
        exigir(payload.videoId() != null, "videoId");
        exigir(payload.tentativa() != null && payload.tentativa() >= 1, "tentativa");
        aplicar(payload, envelope.messageId());
    }

    /** Confere os campos próprios do evento e chama o caso de uso. */
    abstract void aplicar(T payload, UUID messageId);

    static void exigir(boolean valido, String campo) {
        if (!valido) {
            throw new IllegalArgumentException("Campo ausente ou inválido no payload: " + campo);
        }
    }

    private T ler(MensagemEnvelope envelope) {
        try {
            return objectMapper.treeToValue(envelope.payload(), classe);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Payload inválido de " + tipo, e);
        }
    }
}
