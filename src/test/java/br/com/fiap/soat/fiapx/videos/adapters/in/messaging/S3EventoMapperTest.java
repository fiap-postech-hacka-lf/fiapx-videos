package br.com.fiap.soat.fiapx.videos.adapters.in.messaging;

import br.com.fiap.soat.fiapx.videos.adapters.in.messaging.S3EventoMapper.ObjetoCriado;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class S3EventoMapperTest {

    private final S3EventoMapper mapper = new S3EventoMapper(new ObjectMapper());

    @Test
    void exemploDoContrato() throws IOException {
        String corpo = new ClassPathResource("contratos/exemplos/S3ObjectCreated.json")
                .getContentAsString(StandardCharsets.UTF_8);

        assertThat(mapper.objetosCriados(corpo)).containsExactly(new ObjetoCriado(
                "videos/a4c8e4d8-1071-4f2a-9b1c-2d3e4f5a6b7c/3f1c9a2e-8b7d-4c6e-9f10-2a3b4c5d6e7f/original.mp4",
                125829120));
    }

    @Test
    void decodificaAChaveELeVariosRecords() {
        String corpo = """
                {"Records": [
                  {"eventName": "ObjectCreated:Put", "s3": {"object": {"key": "videos/a%3Db/meu+video.mp4", "size": 1}}},
                  {"eventName": "ObjectRemoved:Delete", "s3": {"object": {"key": "videos/apagado", "size": 1}}},
                  {"eventName": "ObjectCreated:Copy", "s3": {"object": {"key": "videos/outro", "size": 2}}}
                ]}""";

        assertThat(mapper.objetosCriados(corpo)).containsExactly(
                new ObjetoCriado("videos/a=b/meu video.mp4", 1), new ObjetoCriado("videos/outro", 2));
    }

    @Test
    void eventoDeTesteDoS3NaoTemObjetos() {
        String corpo = "{\"Service\":\"Amazon S3\",\"Event\":\"s3:TestEvent\",\"Bucket\":\"fiapx-videos-1\"}";

        assertThat(mapper.objetosCriados(corpo)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "nao e json",
            "{}",
            "{\"Records\": []}",
            "{\"Records\": [{\"eventName\": \"ObjectCreated:Put\", \"s3\": {\"object\": {\"key\": \"videos/a\"}}}]}",
            "{\"Records\": [{\"eventName\": \"ObjectCreated:Put\", \"s3\": {\"object\": {\"size\": 1}}}]}",
            "{\"Records\": [{\"eventName\": \"ObjectCreated:Put\", \"s3\": {\"object\": "
                    + "{\"key\": \"videos/%zz\", \"size\": 1}}}]}"
    })
    void corpoQueNaoEUmAvisoDoS3Falha(String corpo) {
        assertThatThrownBy(() -> mapper.objetosCriados(corpo)).isInstanceOf(IllegalArgumentException.class);
    }
}
