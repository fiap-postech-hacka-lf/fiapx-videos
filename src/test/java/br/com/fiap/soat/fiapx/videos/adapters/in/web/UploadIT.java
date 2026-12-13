package br.com.fiap.soat.fiapx.videos.adapters.in.web;

import br.com.fiap.soat.fiapx.videos.application.video.port.VideoRepositoryPort;
import br.com.fiap.soat.fiapx.videos.contratos.ContratoSchemaTest;
import br.com.fiap.soat.fiapx.videos.domain.video.MotivoMudanca;
import br.com.fiap.soat.fiapx.videos.domain.video.MudancaStatus;
import br.com.fiap.soat.fiapx.videos.domain.video.StatusVideo;
import br.com.fiap.soat.fiapx.videos.domain.video.Video;
import br.com.fiap.soat.fiapx.videos.support.IntegracaoTest;
import br.com.fiap.soat.fiapx.videos.support.JwtTestTokens;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import software.amazon.awssdk.services.sqs.model.Message;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** POST /api/videos, PUT na URL emitida e o ObjectCreated até o evento publicado. */
class UploadIT extends IntegracaoTest {

    private static final byte[] ARQUIVO = "conteudo de um video".getBytes();

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private VideoRepositoryPort videos;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private MeterRegistry registry;

    private final String usuario = UUID.randomUUID().toString();

    @Test
    void emiteAUrlPutComOsCabecalhosAssinados() throws Exception {
        JsonNode resposta = solicitado("Minha Aula.MOV", ARQUIVO.length);

        assertThat(resposta.path("status").asText()).isEqualTo("AGUARDANDO_UPLOAD");
        JsonNode upload = resposta.path("upload");
        assertThat(upload.path("metodo").asText()).isEqualTo("PUT");
        assertThat(upload.path("cabecalhos")).isEqualTo(objectMapper.valueToTree(
                Map.of("Content-Type", "video/quicktime", "If-None-Match", "*")));
        assertThat(upload.path("expiraEm").asText()).isNotBlank();
        // QF4-02: o S3Presigner assina o tamanho e o If-None-Match, e não acrescenta checksum
        assertThat(upload.path("url").asText())
                .contains("/" + BUCKET + "/videos/" + usuario + "/" + resposta.path("videoId").asText()
                        + "/original.mov")
                .contains("X-Amz-Expires=900")
                .contains("X-Amz-SignedHeaders=content-length%3Bcontent-type%3Bhost%3Bif-none-match")
                .doesNotContain("x-amz-checksum", "x-amz-sdk-checksum");
    }

    @Test
    void oS3RecusaOutroTamanhoEReenvioEOUploadPoeOVideoNaFila() throws Exception {
        JsonNode resposta = solicitado("aula.mp4", ARQUIVO.length);
        UUID id = UUID.fromString(resposta.path("videoId").asText());
        JsonNode upload = resposta.path("upload");

        assertThat(put(upload, "outro tamanho".getBytes())).isEqualTo(403);
        assertThat(video(id).getStatus()).isEqualTo(StatusVideo.AGUARDANDO_UPLOAD);

        assertThat(put(upload, ARQUIVO)).isEqualTo(200);
        await().until(() -> video(id).getStatus() == StatusVideo.NA_FILA);
        assertThat(put(upload, ARQUIVO)).isEqualTo(412);

        Video video = video(id);
        assertThat(video.getTamanho().bytes()).isEqualTo(ARQUIVO.length);
        assertThat(videos.historico(id)).extracting(MudancaStatus::motivo)
                .containsExactly(MotivoMudanca.UPLOAD_SOLICITADO, MotivoMudanca.UPLOAD_CONCLUIDO);
        assertThat(eventosNoOutbox(id)).isEqualTo(1);

        JsonNode evento = objectMapper.readTree(eventoPublicado(id).body());
        assertThat(ContratoSchemaTest.validar("VideoProntoParaProcessar.v1", evento.toString())).isEmpty();
        assertThat(evento.path("correlationId").asText()).isEqualTo(video.getCorrelationId());
        assertThat(evento.has("causationId")).isFalse();
        assertThat(evento.path("payload").path("usuarioId").asText()).isEqualTo(usuario);
        assertThat(evento.path("payload").path("tentativa").asInt()).isEqualTo(1);
        assertThat(evento.path("payload").path("tamanhoBytes").asLong()).isEqualTo(ARQUIVO.length);
        assertThat(evento.path("payload").path("chaveVideo").asText()).isEqualTo(video.getChaveVideo());
    }

    @Test
    void avisoRepetidoNaoMudaNada() throws Exception {
        JsonNode resposta = solicitado("aula.mp4", ARQUIVO.length);
        UUID id = UUID.fromString(resposta.path("videoId").asText());
        put(resposta.path("upload"), ARQUIVO);
        await().until(() -> video(id).getStatus() == StatusVideo.NA_FILA);

        double antes = ignorados("fora_de_ordem");
        avisar(video(id).getChaveVideo(), ARQUIVO.length);

        await().until(() -> ignorados("fora_de_ordem") > antes && mensagensNaFila(UPLOADS.fila()) == 0);
        assertThat(videos.historico(id)).hasSize(2);
        assertThat(eventosNoOutbox(id)).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({
            "videos/fora-do-padrao.mp4, chave_invalida",
            "videos/u/3f1c9a2e-8b7d-4c6e-9f10-2a3b4c5d6e7f/original.mp4, sem_video"
    })
    void objetoSemVideoEIgnoradoEApagado(String chave, String motivo) {
        double antes = ignorados(motivo);

        avisar(chave, 1);

        await().until(() -> ignorados(motivo) > antes && mensagensNaFila(UPLOADS.fila()) == 0);
    }

    @Test
    void corpoInvalidoVaiParaADlq() {
        SQS.sendMessage(r -> r.queueUrl(UPLOADS.fila()).messageBody("isto nao e um aviso do S3"));

        List<Message> mortas = new ArrayList<>();
        await().atMost(java.time.Duration.ofSeconds(20)).until(() -> {
            mortas.addAll(receber(UPLOADS.dlq()));
            return !mortas.isEmpty();
        });
        assertThat(mortas).extracting(Message::body).containsExactly("isto nao e um aviso do S3");
    }

    @ParameterizedTest
    @CsvSource({
            "'{\"tamanhoBytes\": 10}', 400, REQUISICAO_INVALIDA",
            "'{\"nomeArquivo\": \"a.mp4\", \"tamanhoBytes\": 0}', 400, REQUISICAO_INVALIDA",
            "'{\"nomeArquivo\": \"a.mp4\"}', 400, REQUISICAO_INVALIDA",
            "'nao e json', 400, REQUISICAO_INVALIDA",
            "'{\"nomeArquivo\": \"a.wmv\", \"tamanhoBytes\": 10}', 400, FORMATO_NAO_SUPORTADO",
            "'{\"nomeArquivo\": \"a.mp4\", \"tamanhoBytes\": 629145600}', 413, TAMANHO_EXCEDIDO"
    })
    void pedidoRecusadoNaoCriaVideo(String corpo, int esperado, String codigo) throws Exception {
        solicitar(corpo)
                .andExpect(status().is(esperado))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.codigo").value(codigo));

        assertThat(videos.contarEmAndamento(usuario)).isZero();
    }

    @Test
    void oDecimoPrimeiroEmAndamentoEhRecusado() throws Exception {
        for (int i = 0; i < 10; i++) {
            solicitado("aula.mp4", 10);
        }

        solicitar(corpo("aula.mp4", 10))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("LIMITE_EM_ANDAMENTO"));

        assertThat(videos.contarEmAndamento(usuario)).isEqualTo(10);
    }

    private ResultActions solicitar(String corpo) throws Exception {
        return mockMvc.perform(post("/api/videos")
                .header("Authorization", "Bearer " + JwtTestTokens.valido(usuario))
                .header("X-Correlation-Id", "corr-" + usuario)
                .contentType(MediaType.APPLICATION_JSON)
                .content(corpo));
    }

    private static String corpo(String nome, long tamanho) {
        return "{\"nomeArquivo\": \"" + nome + "\", \"tamanhoBytes\": " + tamanho + ", \"contentType\": \"\"}";
    }

    private JsonNode solicitado(String nome, long tamanho) throws Exception {
        String resposta = solicitar(corpo(nome, tamanho))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", org.hamcrest.Matchers.startsWith("/api/videos/")))
                .andExpect(header().string("X-Correlation-Id", "corr-" + usuario))
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(resposta);
    }

    /** Como o navegador: os cabeçalhos devolvidos, e o Content-Length tirado do arquivo. */
    private static int put(JsonNode upload, byte[] arquivo) throws IOException, InterruptedException {
        HttpRequest.Builder pedido = HttpRequest.newBuilder(URI.create(upload.path("url").asText()))
                .PUT(HttpRequest.BodyPublishers.ofByteArray(arquivo));
        upload.path("cabecalhos").properties()
                .forEach(c -> pedido.header(c.getKey(), c.getValue().asText()));
        try (HttpClient cliente = HttpClient.newHttpClient()) {
            return cliente.send(pedido.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
        }
    }

    private void avisar(String chave, long tamanho) {
        String aviso = "{\"Records\": [{\"eventName\": \"ObjectCreated:Put\", \"s3\": {\"object\": "
                + "{\"key\": \"" + chave + "\", \"size\": " + tamanho + "}}}]}";
        SQS.sendMessage(r -> r.queueUrl(UPLOADS.fila()).messageBody(aviso));
    }

    private Video video(UUID id) {
        return videos.buscarPorId(id).orElseThrow();
    }

    private double ignorados(String motivo) {
        return registry.counter("fiapx.videos.evento_ignorado", "motivo", motivo).count();
    }

    private int eventosNoOutbox(UUID videoId) {
        return jdbc.queryForObject("select count(*) from outbox where envelope::text like ?", Integer.class,
                "%" + videoId + "%");
    }

    /** A fila assinante é de todos os testes: procura a mensagem deste vídeo. */
    private Message eventoPublicado(UUID videoId) {
        List<Message> recebidas = new ArrayList<>();
        await().until(() -> {
            receber(UPLOADS.filaProcessamento()).stream()
                    .filter(m -> m.body().contains(videoId.toString()))
                    .forEach(recebidas::add);
            return !recebidas.isEmpty();
        });
        Message evento = recebidas.getFirst();
        assertThat(evento.messageAttributes().get("type").stringValue()).isEqualTo("VideoProntoParaProcessar");
        return evento;
    }
}
