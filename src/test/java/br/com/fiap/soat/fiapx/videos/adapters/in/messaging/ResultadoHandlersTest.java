package br.com.fiap.soat.fiapx.videos.adapters.in.messaging;

import br.com.fiap.soat.fiapx.videos.application.mensageria.MensagemEnvelope;
import br.com.fiap.soat.fiapx.videos.application.mensageria.MensagemHandler;
import br.com.fiap.soat.fiapx.videos.application.video.AplicarResultadoUseCase;
import br.com.fiap.soat.fiapx.videos.domain.video.CodigoErro;
import br.com.fiap.soat.fiapx.videos.domain.video.ResultadoProcessamento;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** Contrato do consumidor: os exemplos do fiapx-arquitetura chegam ao caso de uso. */
class ResultadoHandlersTest {

    private static final UUID VIDEO = UUID.fromString("3f1c9a2e-8b7d-4c6e-9f10-2a3b4c5d6e7f");

    private final ObjectMapper objectMapper = Jackson2ObjectMapperBuilder.json().build();
    private final AplicarResultadoUseCase casoDeUso = mock(AplicarResultadoUseCase.class);

    @Test
    void iniciado() throws IOException {
        MensagemEnvelope envelope = exemplo("ProcessamentoIniciado");

        handler("ProcessamentoIniciado").processar(envelope);

        verify(casoDeUso).iniciado(VIDEO, 1, envelope.messageId());
    }

    @Test
    void concluido() throws IOException {
        MensagemEnvelope envelope = exemplo("ProcessamentoConcluido");

        handler("ProcessamentoConcluido").processar(envelope);

        verify(casoDeUso).concluido(VIDEO, 1, new ResultadoProcessamento(
                "zips/a4c8e4d8-1071-4f2a-9b1c-2d3e4f5a6b7c/" + VIDEO + "/frames.zip", 300,
                new BigDecimal("299.8"), 734003200L), envelope.messageId());
    }

    @Test
    void falhou() throws IOException {
        MensagemEnvelope envelope = exemplo("ProcessamentoFalhou");

        handler("ProcessamentoFalhou").processar(envelope);

        verify(casoDeUso).falhou(UUID.fromString("7b2d4f6a-1c3e-4a5b-8d9f-0e1a2b3c4d5e"), 1,
                CodigoErro.VIDEO_INVALIDO, envelope.messageId());
    }

    @ParameterizedTest
    @CsvSource({
            "ProcessamentoIniciado, videoId", "ProcessamentoIniciado, tentativa",
            "ProcessamentoConcluido, videoId", "ProcessamentoConcluido, tentativa",
            "ProcessamentoConcluido, chaveZip", "ProcessamentoConcluido, qtdFrames",
            "ProcessamentoConcluido, duracaoSegundos", "ProcessamentoConcluido, tamanhoZipBytes",
            "ProcessamentoFalhou, videoId", "ProcessamentoFalhou, tentativa", "ProcessamentoFalhou, codigoErro"
    })
    void payloadSemCampoObrigatorioNaoEhAplicado(String tipo, String campo) throws IOException {
        MensagemEnvelope envelope = exemplo(tipo);
        ((ObjectNode) envelope.payload()).remove(campo);

        assertThatThrownBy(() -> handler(tipo).processar(envelope))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining(campo);
        verifyNoInteractions(casoDeUso);
    }

    @Test
    void codigoDeErroDesconhecidoNaoEhAplicado() throws IOException {
        MensagemEnvelope envelope = exemplo("ProcessamentoFalhou");
        ((ObjectNode) envelope.payload()).put("codigoErro", "OUTRO");

        assertThatThrownBy(() -> handler("ProcessamentoFalhou").processar(envelope))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(casoDeUso);
    }

    private MensagemHandler handler(String tipo) {
        return switch (tipo) {
            case "ProcessamentoIniciado" -> new ProcessamentoIniciadoHandler(casoDeUso, objectMapper);
            case "ProcessamentoConcluido" -> new ProcessamentoConcluidoHandler(casoDeUso, objectMapper);
            default -> new ProcessamentoFalhouHandler(casoDeUso, objectMapper);
        };
    }

    private MensagemEnvelope exemplo(String tipo) throws IOException {
        try (InputStream json = getClass().getResourceAsStream("/contratos/exemplos/" + tipo + ".v1.json")) {
            return objectMapper.readValue(json, MensagemEnvelope.class);
        }
    }
}
