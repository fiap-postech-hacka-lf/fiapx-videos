package br.com.fiap.soat.fiapx.videos.adapters.in.web;

import br.com.fiap.soat.fiapx.videos.application.video.port.VideoRepositoryPort;
import br.com.fiap.soat.fiapx.videos.domain.video.CodigoErro;
import br.com.fiap.soat.fiapx.videos.domain.video.StatusVideo;
import br.com.fiap.soat.fiapx.videos.domain.video.Video;
import br.com.fiap.soat.fiapx.videos.support.IntegracaoTest;
import br.com.fiap.soat.fiapx.videos.support.JwtTestTokens;
import br.com.fiap.soat.fiapx.videos.support.VideosDeTeste;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Lista, detalhe e download (CA04.1 a CA04.4 e CA05.1 a CA05.3). */
class ConsultaDownloadIT extends IntegracaoTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private VideoRepositoryPort repositorio;

    private final String usuario = UUID.randomUUID().toString();
    private final Instant agora = Instant.now().truncatedTo(ChronoUnit.MILLIS);
    private VideosDeTeste videos;

    @BeforeEach
    void preparar() {
        videos = new VideosDeTeste(repositorio);
    }

    @Test
    void listaSoOsDoDonoDoMaisRecenteParaOMaisAntigo() throws Exception {
        Video antigo = videos.aguardandoUpload(usuario, agora.minusSeconds(60));
        Video recente = videos.concluido(usuario, agora);
        videos.aguardandoUpload(UUID.randomUUID().toString(), agora);

        JsonNode pagina = corpo(pedir("/api/videos").andExpect(status().isOk()));

        assertThat(pagina.path("total").asInt()).isEqualTo(2);
        assertThat(pagina.path("pagina").asInt()).isZero();
        assertThat(pagina.path("tamanho").asInt()).isEqualTo(20);
        assertThat(pagina.path("itens")).extracting(i -> i.path("id").asText())
                .containsExactly(recente.getId().toString(), antigo.getId().toString());
        JsonNode concluido = pagina.path("itens").get(0);
        assertThat(concluido.path("qtdFrames").asInt()).isEqualTo(300);
        assertThat(Instant.parse(concluido.path("expiraEm").asText())).isEqualTo(agora.plus(Duration.ofDays(7)));
        // Campos ausentes são omitidos, e não null
        assertThat(pagina.path("itens").get(1).fieldNames()).toIterable()
                .containsExactlyInAnyOrder("id", "nomeArquivo", "tamanhoBytes", "status", "tentativa", "criadoEm",
                        "atualizadoEm");
    }

    @Test
    void pagina() throws Exception {
        for (int i = 0; i < 25; i++) {
            videos.aguardandoUpload(usuario, agora.minusSeconds(i));
        }

        JsonNode primeira = corpo(pedir("/api/videos"));
        JsonNode segunda = corpo(pedir("/api/videos?pagina=1"));
        JsonNode longe = corpo(pedir("/api/videos?pagina=2147483647&tamanho=100").andExpect(status().isOk()));

        assertThat(primeira.path("itens")).hasSize(20);
        assertThat(primeira.path("total").asInt()).isEqualTo(25);
        assertThat(segunda.path("itens")).hasSize(5);
        assertThat(longe.path("itens")).isEmpty();
        assertThat(longe.path("total").asInt()).isEqualTo(25);
    }

    @ParameterizedTest
    @ValueSource(strings = {"pagina=-1", "tamanho=0", "tamanho=101", "pagina=abc"})
    void paginacaoForaDosLimites(String consulta) throws Exception {
        pedir("/api/videos?" + consulta)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("REQUISICAO_INVALIDA"));
    }

    @Test
    void detalheDeUmVideoQueFalhouTrazCodigoTentativaEHistorico() throws Exception {
        Video video = videos.falhou(usuario, CodigoErro.VIDEO_INVALIDO, agora);

        JsonNode detalhe = corpo(pedir("/api/videos/" + video.getId()).andExpect(status().isOk()));

        assertThat(detalhe.path("status").asText()).isEqualTo("FALHOU");
        assertThat(detalhe.path("codigoErro").asText()).isEqualTo("VIDEO_INVALIDO");
        assertThat(detalhe.path("formato").asText()).isEqualTo("mp4");
        assertThat(detalhe.path("tentativa").asInt()).isEqualTo(1);
        assertThat(detalhe.path("reprocessavel").asBoolean()).isTrue();
        assertThat(detalhe.has("concluidoEm")).isFalse();
        assertThat(detalhe.path("historico")).extracting(m -> m.path("motivo").asText())
                .containsExactly("UploadSolicitado", "UploadConcluido", "ProcessamentoIniciado",
                        "ProcessamentoFalhou");
        assertThat(detalhe.path("historico").get(0).has("de")).isFalse();
        assertThat(detalhe.path("historico").get(3).path("codigoErro").asText()).isEqualTo("VIDEO_INVALIDO");
    }

    @Test
    void videoDeOutroUsuarioInexistenteOuComIdInvalidoEh404() throws Exception {
        Video alheio = videos.concluido(UUID.randomUUID().toString(), agora);

        for (String id : new String[] {alheio.getId().toString(), UUID.randomUUID().toString(), "nao-e-uuid"}) {
            for (String rota : new String[] {"/api/videos/" + id, "/api/videos/" + id + "/download"}) {
                pedir(rota)
                        .andExpect(status().isNotFound())
                        .andExpect(jsonPath("$.codigo").value("VIDEO_NAO_ENCONTRADO"));
            }
        }
    }

    @Test
    void downloadEntregaOArquivoComoAnexoPorNoMaximo15MinutosSemRegistrarAUrl() throws Exception {
        Video video = videos.concluido(usuario, agora);
        S3.putObject(r -> r.bucket(BUCKET).key(video.getChaveZip()),
                software.amazon.awssdk.core.sync.RequestBody.fromString("zip"));
        ListAppender<ILoggingEvent> registro = new ListAppender<>();
        Logger raiz = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        registro.start();
        raiz.addAppender(registro);

        JsonNode download;
        try {
            download = corpo(pedir("/api/videos/" + video.getId() + "/download").andExpect(status().isOk()));
        } finally {
            raiz.detachAppender(registro);
        }

        String url = download.path("url").asText();
        assertThat(url).contains("/" + video.getChaveZip(), "X-Amz-Expires=900");
        assertThat(Instant.parse(download.path("expiraEm").asText()))
                .isBeforeOrEqualTo(Instant.now().plus(Duration.ofMinutes(15)));
        try (HttpClient cliente = HttpClient.newHttpClient()) {
            HttpResponse<String> arquivo = cliente.send(HttpRequest.newBuilder(URI.create(url)).build(),
                    HttpResponse.BodyHandlers.ofString());
            assertThat(arquivo.statusCode()).isEqualTo(200);
            assertThat(arquivo.body()).isEqualTo("zip");
            assertThat(arquivo.headers().firstValue("content-disposition"))
                    .contains("attachment; filename=\"frames-" + video.getId() + ".zip\"");
        }
        assertThat(registro.list).isNotEmpty().allSatisfy(evento ->
                assertThat(evento.getFormattedMessage() + evento.getKeyValuePairs()).doesNotContain("X-Amz-"));
    }

    @Test
    void downloadAntesDeConcluirEh409() throws Exception {
        Video video = videos.processando(usuario, agora);

        pedir("/api/videos/" + video.getId() + "/download")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("ESTADO_INVALIDO"));
    }

    @Test
    void downloadDepoisDaRetencaoEh410EOStatusContinuaConcluido() throws Exception {
        Video video = videos.concluido(usuario, agora.minus(Duration.ofDays(7)).minusSeconds(60));

        pedir("/api/videos/" + video.getId() + "/download")
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.codigo").value("ARQUIVO_EXPIRADO"));

        assertThat(repositorio.buscarPorId(video.getId()).orElseThrow().getStatus())
                .isEqualTo(StatusVideo.CONCLUIDO);
    }

    private ResultActions pedir(String rota) throws Exception {
        return mockMvc.perform(get(URI.create(rota))
                .header("Authorization", "Bearer " + JwtTestTokens.valido(usuario)));
    }

    private JsonNode corpo(ResultActions resposta) throws Exception {
        return objectMapper.readTree(resposta.andReturn().getResponse().getContentAsString());
    }
}
