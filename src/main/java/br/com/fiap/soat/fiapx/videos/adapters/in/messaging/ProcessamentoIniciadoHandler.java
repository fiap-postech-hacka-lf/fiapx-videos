package br.com.fiap.soat.fiapx.videos.adapters.in.messaging;

import br.com.fiap.soat.fiapx.videos.application.video.AplicarResultadoUseCase;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.UUID;

/** {@code ProcessamentoIniciado} v1: NA_FILA → PROCESSANDO. */
@Component
public class ProcessamentoIniciadoHandler extends ResultadoHandler<ProcessamentoIniciadoHandler.Iniciado> {

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Iniciado(UUID videoId, Integer tentativa) implements ResultadoHandler.Payload {
    }

    private final AplicarResultadoUseCase aplicarResultado;

    public ProcessamentoIniciadoHandler(AplicarResultadoUseCase aplicarResultado, ObjectMapper objectMapper) {
        super("ProcessamentoIniciado", Iniciado.class, objectMapper);
        this.aplicarResultado = aplicarResultado;
    }

    @Override
    void aplicar(Iniciado p, UUID messageId) {
        aplicarResultado.iniciado(p.videoId(), p.tentativa(), messageId);
    }
}
