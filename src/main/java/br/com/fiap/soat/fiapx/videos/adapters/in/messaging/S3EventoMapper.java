package br.com.fiap.soat.fiapx.videos.adapters.in.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Camada anticorrupção do formato da AWS (eventos.md, seção 5). Só lê a chave e o tamanho. */
@Component
public class S3EventoMapper {

    private static final String EVENTO_DE_TESTE = "s3:TestEvent";

    /** @param chave já decodificada */
    public record ObjetoCriado(String chave, long tamanhoBytes) {
    }

    private final ObjectMapper objectMapper;

    public S3EventoMapper(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * @return os objetos criados; vazio no {@code s3:TestEvent}
     * @throws IllegalArgumentException se o corpo não é um aviso do S3 (a mensagem acaba na DLQ)
     */
    public List<ObjetoCriado> objetosCriados(String corpo) {
        JsonNode raiz = ler(corpo);
        if (EVENTO_DE_TESTE.equals(raiz.path("Event").asText())) {
            return List.of();
        }
        JsonNode registros = raiz.path("Records");
        if (!registros.isArray() || registros.isEmpty()) {
            throw new IllegalArgumentException("Aviso do S3 sem Records");
        }
        List<ObjetoCriado> objetos = new ArrayList<>();
        for (JsonNode registro : registros) {
            if (!registro.path("eventName").asText().startsWith("ObjectCreated:")) {
                continue;
            }
            JsonNode objeto = registro.path("s3").path("object");
            JsonNode chave = objeto.path("key");
            JsonNode tamanho = objeto.path("size");
            if (!chave.isTextual() || !tamanho.isIntegralNumber()) {
                throw new IllegalArgumentException("Aviso do S3 sem a chave ou o tamanho do objeto");
            }
            objetos.add(new ObjetoCriado(URLDecoder.decode(chave.asText(), StandardCharsets.UTF_8),
                    tamanho.asLong()));
        }
        return objetos;
    }

    private JsonNode ler(String corpo) {
        try {
            return objectMapper.readTree(corpo);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Aviso do S3 não é JSON", e);
        }
    }
}
