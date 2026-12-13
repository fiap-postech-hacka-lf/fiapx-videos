package br.com.fiap.soat.fiapx.videos.bdd;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import software.amazon.awssdk.services.sqs.model.Message;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** O que o Vídeos publicou no tópico dele, lido da fila que o assina sem filtro. */
class EventosObservados {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final Supplier<List<Message>> fila;
    private final List<JsonNode> recebidos = new ArrayList<>();

    EventosObservados(Supplier<List<Message>> fila) {
        this.fila = fila;
    }

    /** O que já chegou daquele tipo para o vídeo; busca o que houver de novo na fila. */
    List<JsonNode> de(String tipo, String videoId) {
        fila.get().forEach(mensagem -> recebidos.add(ler(mensagem.body())));
        return recebidos.stream()
                .filter(e -> e.path("type").asText().equals(tipo) && e.path("videoId").asText().equals(videoId))
                .toList();
    }

    private static JsonNode ler(String corpo) {
        try {
            return JSON.readTree(corpo);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException(e);
        }
    }
}
