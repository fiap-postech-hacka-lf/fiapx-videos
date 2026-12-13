package br.com.fiap.soat.fiapx.videos.adapters.in.messaging;

import br.com.fiap.soat.fiapx.videos.application.video.AplicarResultadoUseCase;
import br.com.fiap.soat.fiapx.videos.domain.video.ResultadoProcessamento;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * {@code ProcessamentoConcluido} v1: → CONCLUIDO. O {@code concluidoEm} do evento é informativo: vale o do
 * relógio do Vídeos.
 */
@Component
public class ProcessamentoConcluidoHandler extends ResultadoHandler<ProcessamentoConcluidoHandler.Concluido> {

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Concluido(UUID videoId, Integer tentativa, String chaveZip, Integer qtdFrames,
                     BigDecimal duracaoSegundos, Long tamanhoZipBytes) implements ResultadoHandler.Payload {
    }

    private final AplicarResultadoUseCase aplicarResultado;

    public ProcessamentoConcluidoHandler(AplicarResultadoUseCase aplicarResultado, ObjectMapper objectMapper) {
        super("ProcessamentoConcluido", Concluido.class, objectMapper);
        this.aplicarResultado = aplicarResultado;
    }

    @Override
    void aplicar(Concluido p, UUID messageId) {
        exigir(p.chaveZip() != null && !p.chaveZip().isBlank(), "chaveZip");
        exigir(p.qtdFrames() != null && p.qtdFrames() >= 1, "qtdFrames");
        exigir(p.duracaoSegundos() != null && p.duracaoSegundos().signum() > 0, "duracaoSegundos");
        exigir(p.tamanhoZipBytes() != null && p.tamanhoZipBytes() >= 1, "tamanhoZipBytes");
        aplicarResultado.concluido(p.videoId(), p.tentativa(), new ResultadoProcessamento(p.chaveZip(),
                p.qtdFrames(), p.duracaoSegundos(), p.tamanhoZipBytes()), messageId);
    }
}
