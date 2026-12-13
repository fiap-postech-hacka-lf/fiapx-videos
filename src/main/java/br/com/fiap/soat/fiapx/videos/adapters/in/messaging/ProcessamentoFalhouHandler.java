package br.com.fiap.soat.fiapx.videos.adapters.in.messaging;

import br.com.fiap.soat.fiapx.videos.application.video.AplicarResultadoUseCase;
import br.com.fiap.soat.fiapx.videos.domain.video.CodigoErro;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.UUID;

/** {@code ProcessamentoFalhou} v1: → FALHOU, com o {@code VideoFalhou} no outbox. */
@Component
public class ProcessamentoFalhouHandler extends ResultadoHandler<ProcessamentoFalhouHandler.Falhou> {

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Falhou(UUID videoId, Integer tentativa, CodigoErro codigoErro) implements ResultadoHandler.Payload {
    }

    private final AplicarResultadoUseCase aplicarResultado;

    public ProcessamentoFalhouHandler(AplicarResultadoUseCase aplicarResultado, ObjectMapper objectMapper) {
        super("ProcessamentoFalhou", Falhou.class, objectMapper);
        this.aplicarResultado = aplicarResultado;
    }

    @Override
    void aplicar(Falhou p, UUID messageId) {
        exigir(p.codigoErro() != null, "codigoErro");
        aplicarResultado.falhou(p.videoId(), p.tentativa(), p.codigoErro(), messageId);
    }
}
