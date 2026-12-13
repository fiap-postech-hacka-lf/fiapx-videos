package br.com.fiap.soat.fiapx.videos.bdd;

import br.com.fiap.soat.fiapx.videos.contratos.ContratoSchemaTest;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.MessageAttributeValue;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

/** O Processador ainda não existe: os passos publicam os exemplos do contrato no tópico dele. */
class ProcessadorSimulado {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final SnsClient sns;
    private final String topico;

    ProcessadorSimulado(SnsClient sns, String topico) {
        this.sns = sns;
        this.topico = topico;
    }

    void iniciou(String videoId, int tentativa) {
        publicar("ProcessamentoIniciado", videoId, tentativa, payload -> {
        });
    }

    void concluiu(String videoId, int tentativa, String chaveZip) {
        publicar("ProcessamentoConcluido", videoId, tentativa, payload -> payload.put("chaveZip", chaveZip));
    }

    void falhou(String videoId, int tentativa, String codigoErro) {
        publicar("ProcessamentoFalhou", videoId, tentativa, payload -> payload.put("codigoErro", codigoErro));
    }

    private void publicar(String tipo, String videoId, int tentativa, Consumer<ObjectNode> ajuste) {
        ObjectNode envelope = exemplo(tipo);
        envelope.put("messageId", UUID.randomUUID().toString()).put("videoId", videoId);
        ObjectNode payload = (ObjectNode) envelope.get("payload");
        payload.put("videoId", videoId).put("tentativa", tentativa);
        ajuste.accept(payload);
        String mensagem = envelope.toString();
        assertThat(ContratoSchemaTest.validar(tipo + ".v1", mensagem)).isEmpty();

        sns.publish(r -> r.topicArn(topico).message(mensagem).messageAttributes(Map.of("type",
                MessageAttributeValue.builder().dataType("String").stringValue(tipo).build())));
    }

    private static ObjectNode exemplo(String tipo) {
        try (InputStream json = ProcessadorSimulado.class
                .getResourceAsStream("/contratos/exemplos/" + tipo + ".v1.json")) {
            return (ObjectNode) JSON.readTree(json);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
