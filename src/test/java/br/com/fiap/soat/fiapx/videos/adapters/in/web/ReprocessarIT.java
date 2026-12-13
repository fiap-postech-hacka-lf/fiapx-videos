package br.com.fiap.soat.fiapx.videos.adapters.in.web;

import br.com.fiap.soat.fiapx.videos.application.video.port.VideoRepositoryPort;
import br.com.fiap.soat.fiapx.videos.contratos.ContratoSchemaTest;
import br.com.fiap.soat.fiapx.videos.domain.video.CodigoErro;
import br.com.fiap.soat.fiapx.videos.domain.video.MotivoMudanca;
import br.com.fiap.soat.fiapx.videos.domain.video.MudancaStatus;
import br.com.fiap.soat.fiapx.videos.domain.video.StatusVideo;
import br.com.fiap.soat.fiapx.videos.domain.video.Video;
import br.com.fiap.soat.fiapx.videos.support.IntegracaoTest;
import br.com.fiap.soat.fiapx.videos.support.JwtTestTokens;
import br.com.fiap.soat.fiapx.videos.support.VideosDeTeste;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** POST /api/videos/{id}/reprocessar (CA07.1 a CA07.3, CA07.5 e CA07.6). */
class ReprocessarIT extends IntegracaoTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private VideoRepositoryPort repositorio;
    @Autowired
    private JdbcTemplate jdbc;

    private final String usuario = UUID.randomUUID().toString();
    private VideosDeTeste videos;

    @BeforeEach
    void preparar() {
        videos = new VideosDeTeste(repositorio);
    }

    @Test
    void aceitoVoltaParaAFilaComATentativaNovaEPublica() throws Exception {
        Video video = videos.falhou(usuario, CodigoErro.VIDEO_INVALIDO, Instant.now());

        String resposta = reprocessar(video.getId().toString())
                .andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();

        JsonNode resumo = objectMapper.readTree(resposta);
        assertThat(resumo.path("status").asText()).isEqualTo("NA_FILA");
        assertThat(resumo.path("tentativa").asInt()).isEqualTo(2);
        assertThat(resumo.has("codigoErro")).isFalse();
        Video salvo = atual(video);
        assertThat(salvo.getCorrelationId()).isEqualTo("corr-reprocesso");
        assertThat(repositorio.historico(video.getId())).extracting(MudancaStatus::motivo)
                .last().isEqualTo(MotivoMudanca.REPROCESSAMENTO_SOLICITADO);

        List<String> publicados = prontos(video);
        assertThat(publicados).hasSize(1);
        assertThat(ContratoSchemaTest.validar("VideoProntoParaProcessar.v1", publicados.getFirst())).isEmpty();
        JsonNode evento = objectMapper.readTree(publicados.getFirst());
        assertThat(evento.path("payload").path("tentativa").asInt()).isEqualTo(2);
        assertThat(evento.path("correlationId").asText()).isEqualTo("corr-reprocesso");
        assertThat(evento.has("causationId")).isFalse();
    }

    @ParameterizedTest
    @CsvSource({
            "FORMATO_NAO_SUPORTADO, 0, 409, REPROCESSAMENTO_NAO_PERMITIDO",
            "DURACAO_EXCEDIDA, 0, 409, REPROCESSAMENTO_NAO_PERMITIDO",
            "ARQUIVO_EXPIRADO, 0, 410, ARQUIVO_EXPIRADO",
            // 7 dias de retenção menos 1 h: restam menos que as 3 h exigidas
            "VIDEO_INVALIDO, 167, 410, ARQUIVO_EXPIRADO"
    })
    void recusadoPelasRegrasNaoMudaNada(CodigoErro codigo, int horasAtras, int esperado, String problema)
            throws Exception {
        Video video = videos.falhou(usuario, codigo, Instant.now().minus(Duration.ofHours(horasAtras)));

        reprocessar(video.getId().toString())
                .andExpect(status().is(esperado))
                .andExpect(jsonPath("$.codigo").value(problema));

        assertThat(atual(video).getStatus()).isEqualTo(StatusVideo.FALHOU);
        assertThat(atual(video).getTentativa()).isEqualTo(1);
        assertThat(prontos(video)).isEmpty();
    }

    @Test
    void foraDeFalhouEh409() throws Exception {
        Video video = videos.concluido(usuario, Instant.now());

        reprocessar(video.getId().toString())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("ESTADO_INVALIDO"));
    }

    @Test
    void videoDeOutroUsuarioEh404MesmoForaDeFalhou() throws Exception {
        Video alheio = videos.concluido(UUID.randomUUID().toString(), Instant.now());

        for (String id : new String[] {alheio.getId().toString(), UUID.randomUUID().toString(), "x"}) {
            reprocessar(id)
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.codigo").value("VIDEO_NAO_ENCONTRADO"));
        }
    }

    @Test
    void comDezEmAndamentoEh409() throws Exception {
        Video video = videos.falhou(usuario, CodigoErro.VIDEO_INVALIDO, Instant.now());
        IntStream.range(0, 10).forEach(i -> videos.aguardandoUpload(usuario, Instant.now()));

        reprocessar(video.getId().toString())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("LIMITE_EM_ANDAMENTO"));

        assertThat(atual(video).getStatus()).isEqualTo(StatusVideo.FALHOU);
    }

    @Test
    void doisPedidosSimultaneosSoUmPassa() {
        Video video = videos.falhou(usuario, CodigoErro.VIDEO_INVALIDO, Instant.now());

        List<CompletableFuture<Integer>> pedidos = IntStream.range(0, 2)
                .mapToObj(i -> CompletableFuture.supplyAsync(() -> {
                    try {
                        return reprocessar(video.getId().toString()).andReturn().getResponse().getStatus();
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                }))
                .toList();

        assertThat(pedidos.stream().map(CompletableFuture::join)).containsExactlyInAnyOrder(202, 409);
        assertThat(atual(video).getTentativa()).isEqualTo(2);
        assertThat(prontos(video)).hasSize(1);
    }

    private ResultActions reprocessar(String id) throws Exception {
        return mockMvc.perform(post("/api/videos/{id}/reprocessar", id)
                .header("Authorization", "Bearer " + JwtTestTokens.valido(usuario))
                .header("X-Correlation-Id", "corr-reprocesso"));
    }

    private Video atual(Video video) {
        return repositorio.buscarPorId(video.getId()).orElseThrow();
    }

    private List<String> prontos(Video video) {
        return jdbc.queryForList("select envelope::text from outbox "
                        + "where envelope->>'type' = 'VideoProntoParaProcessar' and envelope->>'videoId' = ?",
                String.class, video.getId().toString());
    }
}
