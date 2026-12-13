package br.com.fiap.soat.fiapx.videos.adapters.out.persistence.video;

import br.com.fiap.soat.fiapx.videos.support.IntegracaoTest;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** O banco é a rede de segurança do domínio: cada restrição recusa o dado inválido. */
class VideosSchemaIT extends IntegracaoTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private Flyway flyway;

    @Test
    void flywayAplicouV1EV2DoZero() {
        assertThat(Arrays.stream(flyway.info().applied()).map(m -> m.getVersion().getVersion()))
                .containsExactly("1", "2");
    }

    @Test
    void videoValidoEhAceito() {
        assertThatCode(() -> inserir("status", "'NA_FILA'")).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', quoteCharacter = '"', value = {
            "status; 'PERDIDO'; ck_videos_status",
            "formato; 'wmv'; ck_videos_formato",
            "tamanho_bytes; 0; ck_videos_tamanho",
            "tamanho_bytes; 524288001; ck_videos_tamanho",
            "tentativa; 0; ck_videos_tentativa",
            "status; 'FALHOU'; ck_videos_erro",
            "codigo_erro; 'ERRO_INTERNO'; ck_videos_erro",
            "status; 'CONCLUIDO'; ck_videos_concluido"})
    void restricaoRecusaDadoInvalido(String coluna, String valor, String restricao) {
        assertThatThrownBy(() -> inserir(coluna, valor))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining(restricao);
    }

    @Test
    void chaveDoVideoEhUnica() {
        String chave = "'videos/u/" + UUID.randomUUID() + "/original.mp4'";
        inserir("chave_video", chave);

        assertThatThrownBy(() -> inserir("chave_video", chave))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_videos_chave_video");
    }

    /** Insere um vídeo válido, trocando o valor SQL de uma coluna. */
    private void inserir(String coluna, String valor) {
        var colunas = new LinkedHashMap<String, String>();
        colunas.put("id", "gen_random_uuid()");
        colunas.put("usuario_id", "'schema-it'");
        colunas.put("nome_arquivo", "'a.mp4'");
        colunas.put("formato", "'mp4'");
        colunas.put("tamanho_bytes", "10");
        colunas.put("chave_video", "gen_random_uuid()::text");
        colunas.put("status", "'PROCESSANDO'");
        colunas.put("tentativa", "1");
        colunas.put("correlation_id", "'c'");
        // Datas no futuro: os testes de reconciliação não pegam estas linhas
        colunas.put("criado_em", "now() + interval '10 years'");
        colunas.put("atualizado_em", "now() + interval '10 years'");
        colunas.put(coluna, valor);
        jdbc.execute("INSERT INTO videos (" + String.join(",", colunas.keySet()) + ") VALUES ("
                + String.join(",", colunas.values()) + ")");
    }
}
