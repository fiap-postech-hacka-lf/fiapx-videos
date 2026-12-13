package br.com.fiap.soat.fiapx.videos.contratos;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** O validador precisa recusar o que foge do contrato: um que aceita tudo passaria despercebido (QF4-01). */
class ContratoApiTest {

    private static final List<String> CORRELACAO = List.of("X-Correlation-Id");
    private static final String PAGINA = "{\"itens\":[],\"pagina\":0,\"tamanho\":20,\"total\":0}";
    private static final String DETALHE = "{\"id\":\"3f1c9a2e-8b7d-4c6e-9f10-2a3b4c5d6e7f\",\"nomeArquivo\":\"a.mp4\","
            + "\"tamanhoBytes\":1,\"status\":\"NA_FILA\",\"tentativa\":1,\"criadoEm\":\"2026-12-05T11:40:00Z\","
            + "\"atualizadoEm\":\"2026-12-05T11:40:00Z\",\"formato\":\"mp4\",\"reprocessavel\":false,"
            + "\"historico\":[{\"para\":\"NA_FILA\",\"motivo\":\"UploadConcluido\",\"tentativa\":1,"
            + "\"ocorridoEm\":\"2026-12-05T11:40:00Z\"}]}";

    @Test
    void respostasDoContratoSaoAceitas() {
        assertThat(lista(PAGINA)).isEmpty();
        assertThat(detalhe(DETALHE)).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', quoteCharacter = '\'', value = {
            "tipo errado; \"total\":0; \"total\":\"0\"",
            "obrigatório ausente; ,\"total\":0; ''",
            "campo que o contrato não tem; \"total\":0; \"total\":0,\"extra\":1",
            "item inválido; \"itens\":[]; \"itens\":[{}]"
    })
    void paginaForaDoContratoERecusada(String caso, String de, String para) {
        assertThat(lista(PAGINA.replace(de, para))).isNotEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', quoteCharacter = '\'', value = {
            "enum; \"status\":\"NA_FILA\"; \"status\":\"SUMIU\"",
            "tipo dentro do allOf; \"reprocessavel\":false; \"reprocessavel\":\"nao\"",
            "formato de data; \"criadoEm\":\"2026-12-05T11:40:00Z\"; \"criadoEm\":\"ontem\"",
            "campo extra no detalhe; \"formato\":\"mp4\"; \"formato\":\"mp4\",\"usuarioId\":\"x\"",
            "campo extra no histórico; \"motivo\":\"UploadConcluido\"; \"motivo\":\"UploadConcluido\",\"messageId\":\"x\""
    })
    void detalheForaDoContratoERecusado(String caso, String de, String para) {
        assertThat(detalhe(DETALHE.replace(de, para))).isNotEmpty();
    }

    @Test
    void statusTipoECabecalhoTambemSaoConferidos() {
        assertThat(ContratoApi.violacoes("GET", "/api/videos", 418, "application/json", PAGINA, CORRELACAO))
                .isNotEmpty();
        assertThat(ContratoApi.violacoes("GET", "/api/videos", 200, "text/plain", PAGINA, CORRELACAO)).isNotEmpty();
        assertThat(ContratoApi.violacoes("GET", "/api/videos", 200, "application/json", PAGINA, List.of()))
                .isNotEmpty();
    }

    private static List<String> lista(String corpo) {
        return ContratoApi.violacoes("GET", "/api/videos", 200, "application/json", corpo, CORRELACAO);
    }

    private static List<String> detalhe(String corpo) {
        return ContratoApi.violacoes("GET", "/api/videos/3f1c9a2e-8b7d-4c6e-9f10-2a3b4c5d6e7f", 200,
                "application/json;charset=UTF-8", corpo, CORRELACAO);
    }
}
