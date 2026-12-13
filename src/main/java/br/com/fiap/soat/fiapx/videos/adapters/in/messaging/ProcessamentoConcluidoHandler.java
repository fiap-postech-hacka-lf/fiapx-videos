package br.com.fiap.soat.fiapx.videos.adapters.in.messaging;

import br.com.fiap.soat.fiapx.videos.application.mensageria.MensagemEnvelope;
import br.com.fiap.soat.fiapx.videos.application.mensageria.MensagemHandler;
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
public class ProcessamentoConcluidoHandler implements MensagemHandler {

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Payload(UUID videoId, Integer tentativa, String chaveZip, Integer qtdFrames, BigDecimal duracaoSegundos,
                   Long tamanhoZipBytes) {
    }

    private final AplicarResultadoUseCase aplicarResultado;
    private final ObjectMapper objectMapper;

    public ProcessamentoConcluidoHandler(AplicarResultadoUseCase aplicarResultado, ObjectMapper objectMapper) {
        this.aplicarResultado = aplicarResultado;
        this.objectMapper = objectMapper;
    }

    @Override
    public String tipo() {
        return "ProcessamentoConcluido";
    }

    @Override
    public void processar(MensagemEnvelope envelope) {
        Payload p = PayloadResultado.ler(objectMapper, envelope, Payload.class);
        PayloadResultado.exigir(p.videoId() != null, "videoId");
        PayloadResultado.exigir(p.tentativa() != null && p.tentativa() >= 1, "tentativa");
        PayloadResultado.exigir(p.chaveZip() != null && !p.chaveZip().isBlank(), "chaveZip");
        PayloadResultado.exigir(p.qtdFrames() != null && p.qtdFrames() >= 1, "qtdFrames");
        PayloadResultado.exigir(p.duracaoSegundos() != null && p.duracaoSegundos().signum() > 0, "duracaoSegundos");
        PayloadResultado.exigir(p.tamanhoZipBytes() != null && p.tamanhoZipBytes() >= 1, "tamanhoZipBytes");
        aplicarResultado.concluido(p.videoId(), p.tentativa(), new ResultadoProcessamento(p.chaveZip(),
                p.qtdFrames(), p.duracaoSegundos(), p.tamanhoZipBytes()), envelope.messageId());
    }
}
