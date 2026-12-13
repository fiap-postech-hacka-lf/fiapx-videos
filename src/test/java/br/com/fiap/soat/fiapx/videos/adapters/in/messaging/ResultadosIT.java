package br.com.fiap.soat.fiapx.videos.adapters.in.messaging;

import br.com.fiap.soat.fiapx.videos.application.mensageria.MensagemEnvelope;
import br.com.fiap.soat.fiapx.videos.application.mensageria.ProcessadorMensagem;
import br.com.fiap.soat.fiapx.videos.application.video.port.VideoRepositoryPort;
import br.com.fiap.soat.fiapx.videos.contratos.ContratoSchemaTest;
import br.com.fiap.soat.fiapx.videos.domain.video.ChavesArmazenamento;
import br.com.fiap.soat.fiapx.videos.domain.video.CodigoErro;
import br.com.fiap.soat.fiapx.videos.domain.video.MotivoMudanca;
import br.com.fiap.soat.fiapx.videos.domain.video.MudancaStatus;
import br.com.fiap.soat.fiapx.videos.domain.video.StatusVideo;
import br.com.fiap.soat.fiapx.videos.domain.video.Video;
import br.com.fiap.soat.fiapx.videos.support.IntegracaoTest;
import br.com.fiap.soat.fiapx.videos.support.VideosDeTeste;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

/** Os eventos do Processador pela fila de resultados, até o estado, o histórico e o outbox. */
class ResultadosIT extends IntegracaoTest {

    @Autowired
    private VideoRepositoryPort repositorio;
    @Autowired
    private ProcessadorMensagem processador;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private TransactionTemplate transacao;
    @Autowired
    private MeterRegistry registry;

    private final String usuario = UUID.randomUUID().toString();
    private VideosDeTeste videos;

    @BeforeEach
    void preparar() {
        videos = new VideosDeTeste(repositorio);
    }

    @Test
    void iniciadoEConcluidoLevamOVideoAteOFim() {
        Video video = videos.naFila(usuario, Instant.now());

        enviar(iniciado(video));
        await().until(() -> status(video) == StatusVideo.PROCESSANDO);
        enviar(concluido(video));
        await().until(() -> status(video) == StatusVideo.CONCLUIDO);

        Video concluido = atual(video);
        assertThat(concluido.getQtdFrames()).isEqualTo(300);
        assertThat(concluido.getChaveZip()).isEqualTo(ChavesArmazenamento.zip(usuario, video.getId()));
        assertThat(concluido.getConcluidoEm()).isAfter(video.getCriadoEm());
    }

    @Test
    void concluidoSemIniciadoVaiDiretoEOIniciadoAtrasadoEhIgnorado() {
        Video video = videos.naFila(usuario, Instant.now());

        processador.processar(concluido(video));
        double antes = ignorados("estado_final");
        processador.processar(iniciado(video));

        assertThat(status(video)).isEqualTo(StatusVideo.CONCLUIDO);
        assertThat(ignorados("estado_final")).isEqualTo(antes + 1);
        assertThat(motivos(video)).endsWith(MotivoMudanca.UPLOAD_CONCLUIDO, MotivoMudanca.PROCESSAMENTO_CONCLUIDO);
    }

    @Test
    void mensagemRepetidaTemUmEfeitoSo() {
        Video video = videos.processando(usuario, Instant.now());
        MensagemEnvelope falha = falhou(video, CodigoErro.VIDEO_INVALIDO);

        processador.processar(falha);
        processador.processar(falha);

        assertThat(historico(video)).hasSize(4);
        assertThat(historico(video).getLast().messageId()).isEqualTo(falha.messageId());
        assertThat(eventosNoOutbox(video, "VideoFalhou")).hasSize(1);
    }

    @Test
    void falhaPublicaVideoFalhouNoContratoESemEmail() throws Exception {
        Video video = videos.processando(usuario, Instant.now());
        MensagemEnvelope falha = falhou(video, CodigoErro.DURACAO_EXCEDIDA);

        enviar(falha);
        await().until(() -> status(video) == StatusVideo.FALHOU);

        String envelope = eventosNoOutbox(video, "VideoFalhou").getFirst();
        assertThat(ContratoSchemaTest.validar("VideoFalhou.v1", envelope)).isEmpty();
        JsonNode evento = objectMapper.readTree(envelope);
        assertThat(evento.path("correlationId").asText()).isEqualTo("corr-teste");
        assertThat(evento.path("causationId").asText()).isEqualTo(falha.messageId().toString());
        assertThat(evento.path("payload").path("codigoErro").asText()).isEqualTo("DURACAO_EXCEDIDA");
        assertThat(evento.path("payload").path("reprocessavel").asBoolean()).isFalse();
        assertThat(evento.path("payload").path("nomeArquivo").asText()).isEqualTo("aula.mp4");
        assertThat(envelope).doesNotContainIgnoringCase("email");
    }

    @Test
    void concluidoDepoisDaFalhaEhTardioEIgnorado() {
        Video video = videos.falhou(usuario, CodigoErro.TEMPO_ESGOTADO, Instant.now());
        double antes = registry.counter("fiapx.videos.resultado_tardio").count();

        processador.processar(concluido(video));

        assertThat(status(video)).isEqualTo(StatusVideo.FALHOU);
        assertThat(registry.counter("fiapx.videos.resultado_tardio").count()).isEqualTo(antes + 1);
    }

    @Test
    void chaveZipDeOutroVideoNaoEhAplicadaEAMensagemNaoEhDadaPorProcessada() {
        Video video = videos.processando(usuario, Instant.now());
        Video alheio = videos.concluido(UUID.randomUUID().toString(), Instant.now());
        MensagemEnvelope trocada = envelope("ProcessamentoConcluido", video.getId(), Map.of("tentativa", 1,
                "chaveZip", alheio.getChaveZip(), "qtdFrames", 300, "duracaoSegundos", 299.8,
                "tamanhoZipBytes", 1234));

        // Lançar a exceção deixa a mensagem na fila, até ir para a DLQ
        assertThatThrownBy(() -> processador.processar(trocada)).isInstanceOf(IllegalArgumentException.class);

        assertThat(status(video)).isEqualTo(StatusVideo.PROCESSANDO);
        assertThat(atual(video).getChaveZip()).isNull();
        assertThat(historico(video)).hasSize(3);
        assertThat(jdbc.queryForObject("select count(*) from mensagem_processada where message_id = ?",
                Integer.class, trocada.messageId())).isZero();
    }

    @Test
    void resultadoDeVideoInexistenteEhIgnorado() {
        double antes = ignorados("sem_video");

        processador.processar(envelope("ProcessamentoIniciado", UUID.randomUUID(), Map.of("tentativa", 1)));

        assertThat(ignorados("sem_video")).isEqualTo(antes + 1);
    }

    /**
     * Outra transação muda o vídeo entre a leitura e a escrita do consumidor: ele perde o lock otimista, relê e
     * aplica a regra ao que ficou.
     */
    @Test
    void quemPerdeOLockOtimistaRelEReaplica() {
        Video video = videos.processando(usuario, Instant.now());
        MensagemEnvelope conclusao = concluido(video);

        CompletableFuture<Void> consumo = transacao.execute(status -> {
            jdbc.update("update videos set version = version + 1 where id = ?", video.getId());
            CompletableFuture<Void> outra = CompletableFuture.runAsync(() -> processador.processar(conclusao));
            await().until(() -> jdbc.queryForObject(
                    "select count(*) from pg_stat_activity where wait_event_type = 'Lock' "
                            + "and query ilike 'update videos%'", Integer.class) > 0);
            return outra;
        });
        consumo.join();

        assertThat(status(video)).isEqualTo(StatusVideo.CONCLUIDO);
        assertThat(historico(video)).hasSize(4);
    }

    @Test
    void conclusaoEFalhaSimultaneasSoUmaVence() {
        Video video = videos.processando(usuario, Instant.now());

        CompletableFuture.allOf(
                CompletableFuture.runAsync(() -> processador.processar(concluido(video))),
                CompletableFuture.runAsync(() -> processador.processar(falhou(video, CodigoErro.ERRO_INTERNO))))
                .join();

        assertThat(status(video)).isIn(StatusVideo.CONCLUIDO, StatusVideo.FALHOU);
        assertThat(historico(video)).hasSize(4);
        assertThat(eventosNoOutbox(video, "VideoFalhou")).hasSize(status(video) == StatusVideo.FALHOU ? 1 : 0);
    }

    private MensagemEnvelope iniciado(Video video) {
        return envelope("ProcessamentoIniciado", video.getId(), Map.of("tentativa", video.getTentativa()));
    }

    private MensagemEnvelope concluido(Video video) {
        return envelope("ProcessamentoConcluido", video.getId(), Map.of("tentativa", video.getTentativa(),
                "chaveZip", ChavesArmazenamento.zip(usuario, video.getId()), "qtdFrames", 300,
                "duracaoSegundos", 299.8, "tamanhoZipBytes", 1234));
    }

    private MensagemEnvelope falhou(Video video, CodigoErro codigo) {
        return envelope("ProcessamentoFalhou", video.getId(),
                Map.of("tentativa", video.getTentativa(), "codigoErro", codigo.name()));
    }

    private MensagemEnvelope envelope(String tipo, UUID videoId, Map<String, Object> dados) {
        var payload = objectMapper.<com.fasterxml.jackson.databind.node.ObjectNode>valueToTree(dados)
                .put("videoId", videoId.toString());
        return new MensagemEnvelope(UUID.randomUUID(), tipo, 1, "fiapx-processador", videoId, "corr-teste", null,
                Instant.now(), null, payload);
    }

    private void enviar(MensagemEnvelope envelope) {
        try {
            String corpo = objectMapper.writeValueAsString(envelope);
            SQS.sendMessage(r -> r.queueUrl(MENSAGERIA.filaEntrada()).messageBody(corpo));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private Video atual(Video video) {
        return repositorio.buscarPorId(video.getId()).orElseThrow();
    }

    private StatusVideo status(Video video) {
        return atual(video).getStatus();
    }

    private List<MudancaStatus> historico(Video video) {
        return repositorio.historico(video.getId());
    }

    private List<MotivoMudanca> motivos(Video video) {
        return historico(video).stream().map(MudancaStatus::motivo).toList();
    }

    private double ignorados(String motivo) {
        return registry.counter("fiapx.videos.evento_ignorado", "motivo", motivo).count();
    }

    private List<String> eventosNoOutbox(Video video, String tipo) {
        return jdbc.queryForList("select envelope::text from outbox where envelope->>'type' = ? "
                + "and envelope->>'videoId' = ?", String.class, tipo, video.getId().toString());
    }
}
