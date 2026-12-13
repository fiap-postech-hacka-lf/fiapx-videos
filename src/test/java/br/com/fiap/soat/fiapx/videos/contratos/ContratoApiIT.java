package br.com.fiap.soat.fiapx.videos.contratos;

import br.com.fiap.soat.fiapx.videos.application.video.port.VideoRepositoryPort;
import br.com.fiap.soat.fiapx.videos.domain.video.CodigoErro;
import br.com.fiap.soat.fiapx.videos.support.IntegracaoTest;
import br.com.fiap.soat.fiapx.videos.support.JwtTestTokens;
import br.com.fiap.soat.fiapx.videos.support.VideosDeTeste;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Um exemplo de cada resposta que o serviço dá, sucesso e erro. Quem confere o corpo contra o contrato é o
 * {@link ContratoApi}, ligado a todo MockMvc; aqui só se garante que cada status passa por ele.
 */
class ContratoApiIT extends IntegracaoTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private VideoRepositoryPort repositorio;

    private final String usuario = UUID.randomUUID().toString();

    @Test
    void cadaRespostaDoServicoPassaPeloContrato() throws Exception {
        VideosDeTeste videos = new VideosDeTeste(repositorio);
        Instant agora = Instant.now();
        UUID concluido = videos.concluido(usuario, agora).getId();
        UUID vencido = videos.concluido(usuario, agora.minus(Duration.ofDays(8))).getId();
        UUID falhou = videos.falhou(usuario, CodigoErro.VIDEO_INVALIDO, agora).getId();
        UUID naFila = videos.naFila(usuario, agora).getId();
        int antes = ContratoApi.conferidas();

        esperar(201, pedido("{\"nomeArquivo\":\"a.mp4\",\"tamanhoBytes\":10}"));
        esperar(400, pedido("{}"));
        esperar(400, pedido("{\"nomeArquivo\":\"a.wmv\",\"tamanhoBytes\":10}"));
        esperar(413, pedido("{\"nomeArquivo\":\"a.mp4\",\"tamanhoBytes\":629145600}"));
        esperar(200, get("/api/videos"));
        esperar(400, get("/api/videos?tamanho=101"));
        esperar(200, get("/api/videos/{id}", concluido));
        esperar(200, get("/api/videos/{id}", falhou));
        esperar(404, get("/api/videos/{id}", UUID.randomUUID()));
        esperar(200, get("/api/videos/{id}/download", concluido));
        esperar(409, get("/api/videos/{id}/download", naFila));
        esperar(410, get("/api/videos/{id}/download", vencido));
        esperar(409, post("/api/videos/{id}/reprocessar", concluido));
        esperar(202, post("/api/videos/{id}/reprocessar", falhou));
        IntStream.range(0, 10).forEach(i -> videos.aguardandoUpload(usuario, agora));
        esperar(409, pedido("{\"nomeArquivo\":\"a.mp4\",\"tamanhoBytes\":10}"));
        mockMvc.perform(get("/api/videos")).andExpect(status().isUnauthorized());

        assertThat(ContratoApi.conferidas() - antes).isEqualTo(16);
    }

    private static MockHttpServletRequestBuilder pedido(String corpo) {
        return post("/api/videos").contentType(MediaType.APPLICATION_JSON).content(corpo);
    }

    private void esperar(int esperado, MockHttpServletRequestBuilder requisicao) throws Exception {
        mockMvc.perform(requisicao.header("Authorization", "Bearer " + JwtTestTokens.valido(usuario)))
                .andExpect(status().is(esperado));
    }
}
