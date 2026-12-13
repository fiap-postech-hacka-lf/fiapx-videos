package br.com.fiap.soat.fiapx.videos.bdd;

import br.com.fiap.soat.fiapx.videos.application.video.ReconciliarVideosUseCase;
import br.com.fiap.soat.fiapx.videos.contratos.ContratoSchemaTest;
import br.com.fiap.soat.fiapx.videos.domain.video.ChavesArmazenamento;
import br.com.fiap.soat.fiapx.videos.support.JwtTestTokens;
import br.com.fiap.soat.fiapx.videos.support.RelogioDeTeste;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.cucumber.java.After;
import io.cucumber.java.pt.Dado;
import io.cucumber.java.pt.Entao;
import io.cucumber.java.pt.Quando;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import software.amazon.awssdk.core.sync.RequestBody;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Passos do {@code processamento_video.feature}. Cada passo espera o efeito observável (a situação na API, um evento
 * na fila), nunca um {@code sleep}. Uma instância por cenário.
 */
public class ProcessamentoVideoSteps {

    private static final Duration ESPERA = Duration.ofSeconds(15);
    private static final int TAMANHO = 1024;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper mapper;
    @Autowired
    private RelogioDeTeste relogio;
    @Autowired
    private ReconciliarVideosUseCase reconciliar;
    @Autowired
    private MeterRegistry metricas;

    private final ProcessadorSimulado processador = CucumberSpringConfig.processadorSimulado();
    private final EventosObservados eventos = CucumberSpringConfig.eventosObservados();
    private final HttpClient http = HttpClient.newHttpClient();
    /** O {@code sub} de cada usuário do cenário. */
    private final Map<String, String> usuarios = new HashMap<>();

    /** O vídeo de que o cenário está falando. */
    private String videoId;
    private String dono;
    private JsonNode upload;
    private int status;
    private JsonNode corpo;
    private double ignoradosAntes;

    @After
    public void acertarORelogio() {
        relogio.zerar();
    }

    // --- pedidos do usuário

    @Quando("o usuário {word} solicita o upload de {string} com {long} bytes")
    public void solicitaUpload(String usuario, String arquivo, long bytes) throws Exception {
        chamar(usuario, post("/api/videos").contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(Map.of("nomeArquivo", arquivo, "tamanhoBytes", bytes))));
        if (status == 201) {
            videoId = corpo.path("videoId").asText();
            dono = usuario;
            upload = corpo.path("upload");
        }
    }

    @Quando("o usuário {word} envia o arquivo pela URL emitida")
    public void enviaArquivo(String usuario) throws Exception {
        assertThat(usuario).isEqualTo(dono);
        HttpRequest.Builder envio = HttpRequest.newBuilder(URI.create(upload.path("url").asText()))
                .PUT(HttpRequest.BodyPublishers.ofByteArray(new byte[TAMANHO]));
        upload.path("cabecalhos").properties().forEach(c -> envio.header(c.getKey(), c.getValue().asText()));
        assertThat(http.send(envio.build(), HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(200);
    }

    @Quando("o usuário {word} pede o download")
    public void pedeDownload(String usuario) throws Exception {
        chamar(usuario, get("/api/videos/{id}/download", videoId));
    }

    @Quando("o usuário {word} pede o detalhe do vídeo")
    public void pedeDetalhe(String usuario) throws Exception {
        chamar(usuario, get("/api/videos/{id}", videoId));
    }

    @Quando("o usuário {word} pede o reprocessamento")
    public void pedeReprocessamento(String usuario) throws Exception {
        chamar(usuario, post("/api/videos/{id}/reprocessar", videoId));
    }

    // --- situações de partida

    @Dado("um vídeo do usuário {word} que chegou a {word}")
    public void videoQueChegouA(String usuario, String situacao) throws Exception {
        solicitaUpload(usuario, "aula.mp4", TAMANHO);
        assertThat(status).isEqualTo(201);
        if (situacao.equals("AGUARDANDO_UPLOAD")) {
            return;
        }
        enviaArquivo(usuario);
        esperarStatus("NA_FILA");
        switch (situacao) {
            case "NA_FILA" -> {
            }
            case "PROCESSANDO" -> {
                processador.iniciou(videoId, 1);
                esperarStatus("PROCESSANDO");
            }
            case "CONCLUIDO" -> {
                processadorConclui(1);
                esperarStatus("CONCLUIDO");
            }
            // Qualquer outra palavra é o código da falha
            default -> {
                processador.falhou(videoId, 1, situacao);
                esperarStatus("FALHOU");
            }
        }
    }

    @Dado("o usuário {word} tem {int} vídeos em andamento")
    public void temVideosEmAndamento(String usuario, int quantidade) {
        IntStream.range(0, quantidade).forEach(i -> {
            try {
                videoQueChegouA(usuario, "AGUARDANDO_UPLOAD");
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    // --- Processador e relógio

    @Quando("o Processador avisa que começou")
    public void processadorComeca() {
        processador.iniciou(videoId, 1);
    }

    @Quando("o Processador avisa que concluiu a tentativa {int}")
    public void processadorConclui(int tentativa) {
        String chave = ChavesArmazenamento.zip(sub(dono), UUID.fromString(videoId));
        CucumberSpringConfig.s3().putObject(r -> r.bucket(CucumberSpringConfig.bucket()).key(chave),
                RequestBody.fromString("zip-" + videoId));
        ignoradosAntes = ignoradosPorTentativaAntiga();
        processador.concluiu(videoId, tentativa, chave);
    }

    @Quando("o Processador avisa que falhou com {word}")
    public void processadorFalha(String codigo) {
        processador.falhou(videoId, 1, codigo);
    }

    @Quando("passam {int} horas")
    public void passam(int horas) {
        relogio.avancar(Duration.ofHours(horas).plusSeconds(1));
    }

    @Quando("a reconciliação roda")
    public void reconciliacaoRoda() {
        reconciliar.executar();
    }

    // --- o que se observa

    @Entao("a resposta é {int}")
    public void respostaE(int esperado) {
        assertThat(status).as("%s", corpo).isEqualTo(esperado);
    }

    @Entao("a resposta é {int} com o código {word}")
    public void respostaComCodigo(int esperado, String codigo) {
        respostaE(esperado);
        assertThat(corpo.path("codigo").asText()).isEqualTo(codigo);
    }

    @Entao("a URL de upload vale no máximo {int} minutos")
    public void urlDeUploadVale(int minutos) {
        assertThat(Instant.parse(upload.path("expiraEm").asText()))
                .isBeforeOrEqualTo(Instant.now().plus(Duration.ofMinutes(minutos)));
    }

    @Entao("o vídeo passa para {word}")
    public void esperarStatus(String esperado) {
        await().atMost(ESPERA).untilAsserted(() -> assertThat(detalhe().path("status").asText()).isEqualTo(esperado));
    }

    @Entao("o vídeo continua em {word} na tentativa {int}")
    public void continuaEm(String esperado, int tentativa) throws Exception {
        assertThat(detalhe().path("status").asText()).isEqualTo(esperado);
        assertThat(detalhe().path("tentativa").asInt()).isEqualTo(tentativa);
    }

    @Entao("o vídeo falhou com o código {word}")
    public void falhouComCodigo(String codigo) throws Exception {
        esperarStatus("FALHOU");
        assertThat(detalhe().path("codigoErro").asText()).isEqualTo(codigo);
    }

    @Entao("o evento VideoProntoParaProcessar é publicado na tentativa {int}")
    public void prontoPublicado(int tentativa) {
        await().atMost(ESPERA).untilAsserted(() -> assertThat(eventos.de("VideoProntoParaProcessar", videoId))
                .anySatisfy(evento -> {
                    assertThat(ContratoSchemaTest.validar("VideoProntoParaProcessar.v1", evento.toString())).isEmpty();
                    assertThat(evento.path("payload").path("tentativa").asInt()).isEqualTo(tentativa);
                }));
    }

    @Entao("o evento VideoFalhou é publicado com {word} e sem e-mail")
    public void falhaPublicada(String codigo) {
        await().atMost(ESPERA).untilAsserted(() -> assertThat(eventos.de("VideoFalhou", videoId))
                .singleElement().satisfies(evento -> {
                    assertThat(ContratoSchemaTest.validar("VideoFalhou.v1", evento.toString())).isEmpty();
                    assertThat(evento.path("payload").path("codigoErro").asText()).isEqualTo(codigo);
                    assertThat(evento.toString()).doesNotContainIgnoringCase("email").doesNotContain("@");
                }));
    }

    @Entao("nenhum evento VideoFalhou é publicado")
    public void nenhumaFalhaPublicada() {
        // Um evento posterior do mesmo relay chegando é a prova de que não há um VideoFalhou ainda a caminho
        String expirado = videoId;
        try {
            videoQueChegouA("sentinela", "NA_FILA");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        prontoPublicado(1);
        assertThat(eventos.de("VideoFalhou", expirado)).isEmpty();
        videoId = expirado;
    }

    @Entao("o resultado da tentativa antiga é ignorado")
    public void resultadoAntigoIgnorado() {
        await().atMost(ESPERA).until(() -> ignoradosPorTentativaAntiga() > ignoradosAntes);
    }

    @Entao("o usuário {word} baixa o pacote de frames")
    public void baixaPacote(String usuario) throws Exception {
        pedeDownload(usuario);
        respostaE(200);
        assertThat(Instant.parse(corpo.path("expiraEm").asText()))
                .isBeforeOrEqualTo(Instant.now().plus(Duration.ofMinutes(15)));
        HttpResponse<String> arquivo = http.send(
                HttpRequest.newBuilder(URI.create(corpo.path("url").asText())).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(arquivo.statusCode()).isEqualTo(200);
        assertThat(arquivo.body()).isEqualTo("zip-" + videoId);
        assertThat(arquivo.headers().firstValue("Content-Disposition"))
                .hasValue("attachment; filename=\"frames-" + videoId + ".zip\"");
    }

    @Entao("o usuário {word} vê {int} vídeos, do mais recente para o mais antigo")
    public void veVideos(String usuario, int quantidade) throws Exception {
        chamar(usuario, get("/api/videos"));
        respostaE(200);
        List<Instant> criados = corpo.path("itens").findValuesAsText("criadoEm").stream().map(Instant::parse).toList();
        assertThat(criados).hasSize(quantidade).isSortedAccordingTo((a, b) -> b.compareTo(a));
        assertThat(corpo.path("total").asInt()).isEqualTo(quantidade);
    }

    private void chamar(String usuario, MockHttpServletRequestBuilder pedido) throws Exception {
        var resposta = mockMvc.perform(pedido.header("Authorization", "Bearer " + JwtTestTokens.valido(sub(usuario))))
                .andReturn().getResponse();
        status = resposta.getStatus();
        corpo = mapper.readTree(resposta.getContentAsString(StandardCharsets.UTF_8));
    }

    /** O detalhe visto pelo dono, sem mexer na resposta que o cenário está conferindo. */
    private JsonNode detalhe() throws IOException {
        try {
            return mapper.readTree(mockMvc.perform(get("/api/videos/{id}", videoId)
                            .header("Authorization", "Bearer " + JwtTestTokens.valido(sub(dono))))
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private String sub(String usuario) {
        return usuarios.computeIfAbsent(usuario, u -> UUID.randomUUID().toString());
    }

    private double ignoradosPorTentativaAntiga() {
        return metricas.counter("fiapx.videos.evento_ignorado", "motivo", "tentativa_antiga").count();
    }
}
