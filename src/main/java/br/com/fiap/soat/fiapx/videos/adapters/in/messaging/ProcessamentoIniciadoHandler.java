package br.com.fiap.soat.fiapx.videos.adapters.in.messaging;

import br.com.fiap.soat.fiapx.videos.application.mensageria.MensagemEnvelope;
import br.com.fiap.soat.fiapx.videos.application.mensageria.MensagemHandler;
import br.com.fiap.soat.fiapx.videos.application.video.AplicarResultadoUseCase;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.UUID;

/** {@code ProcessamentoIniciado} v1: NA_FILA → PROCESSANDO. */
@Component
public class ProcessamentoIniciadoHandler implements MensagemHandler {

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Payload(UUID videoId, Integer tentativa) {
    }

    private final AplicarResultadoUseCase aplicarResultado;
    private final ObjectMapper objectMapper;

    public ProcessamentoIniciadoHandler(AplicarResultadoUseCase aplicarResultado, ObjectMapper objectMapper) {
        this.aplicarResultado = aplicarResultado;
        this.objectMapper = objectMapper;
    }

    @Override
    public String tipo() {
        return "ProcessamentoIniciado";
    }

    @Override
    public void processar(MensagemEnvelope envelope) {
        Payload p = PayloadResultado.ler(objectMapper, envelope, Payload.class);
        PayloadResultado.exigir(p.videoId() != null, "videoId");
        PayloadResultado.exigir(p.tentativa() != null && p.tentativa() >= 1, "tentativa");
        aplicarResultado.iniciado(p.videoId(), p.tentativa(), envelope.messageId());
    }
}
