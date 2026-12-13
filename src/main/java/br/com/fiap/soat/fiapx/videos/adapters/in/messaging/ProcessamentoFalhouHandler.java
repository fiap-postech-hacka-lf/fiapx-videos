package br.com.fiap.soat.fiapx.videos.adapters.in.messaging;

import br.com.fiap.soat.fiapx.videos.application.mensageria.MensagemEnvelope;
import br.com.fiap.soat.fiapx.videos.application.mensageria.MensagemHandler;
import br.com.fiap.soat.fiapx.videos.application.video.AplicarResultadoUseCase;
import br.com.fiap.soat.fiapx.videos.domain.video.CodigoErro;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.UUID;

/** {@code ProcessamentoFalhou} v1: → FALHOU, com o {@code VideoFalhou} no outbox. */
@Component
public class ProcessamentoFalhouHandler implements MensagemHandler {

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Payload(UUID videoId, Integer tentativa, CodigoErro codigoErro) {
    }

    private final AplicarResultadoUseCase aplicarResultado;
    private final ObjectMapper objectMapper;

    public ProcessamentoFalhouHandler(AplicarResultadoUseCase aplicarResultado, ObjectMapper objectMapper) {
        this.aplicarResultado = aplicarResultado;
        this.objectMapper = objectMapper;
    }

    @Override
    public String tipo() {
        return "ProcessamentoFalhou";
    }

    @Override
    public void processar(MensagemEnvelope envelope) {
        Payload p = PayloadResultado.ler(objectMapper, envelope, Payload.class);
        PayloadResultado.exigir(p.videoId() != null, "videoId");
        PayloadResultado.exigir(p.tentativa() != null && p.tentativa() >= 1, "tentativa");
        PayloadResultado.exigir(p.codigoErro() != null, "codigoErro");
        aplicarResultado.falhou(p.videoId(), p.tentativa(), p.codigoErro(), envelope.messageId());
    }
}
