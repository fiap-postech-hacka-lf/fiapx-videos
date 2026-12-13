package br.com.fiap.soat.fiapx.videos.contratos;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import com.networknt.schema.InputFormat;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SchemaRegistryConfig;
import com.networknt.schema.SpecificationVersion;
import org.springframework.test.web.servlet.MvcResult;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Confere uma resposta HTTP contra o {@code videos.openapi.yaml} copiado: status e tipo de conteúdo documentados,
 * cabeçalhos declarados presentes e corpo válido no schema (o do OpenAPI 3.1 é o JSON Schema 2020-12). Campo que o
 * contrato não declara também é erro, para a API não divergir em silêncio (QF4-01).
 */
public final class ContratoApi {

    private static final String DOCUMENTO = "https://fiapx.local/videos.openapi.json";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final JsonNode CONTRATO = carregar();
    private static final SchemaRegistry SCHEMAS = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12,
            builder -> builder
                    .schemaRegistryConfig(SchemaRegistryConfig.builder().formatAssertionsEnabled(true).build())
                    .schemas(Map.of(DOCUMENTO, CONTRATO.toString())));
    private static final AtomicInteger CONFERIDAS = new AtomicInteger();

    private ContratoApi() {
    }

    /** Ligado a todo MockMvc dos ITs; o que não é rota do contrato passa direto. */
    public static void conferir(MvcResult resultado) throws Exception {
        var pedido = resultado.getRequest();
        var resposta = resultado.getResponse();
        if (operacao(pedido.getMethod(), pedido.getRequestURI()) == null) {
            return;
        }
        assertThat(violacoes(pedido.getMethod(), pedido.getRequestURI(), resposta.getStatus(),
                resposta.getContentType(), resposta.getContentAsString(StandardCharsets.UTF_8),
                resposta.getHeaderNames()))
                .as("%s %s → %d fora do contrato", pedido.getMethod(), pedido.getRequestURI(), resposta.getStatus())
                .isEmpty();
        CONFERIDAS.incrementAndGet();
    }

    public static int conferidas() {
        return CONFERIDAS.get();
    }

    static List<String> violacoes(String metodo, String caminho, int status, String tipo, String corpo,
                                  Collection<String> cabecalhos) {
        JsonNode operacao = operacao(metodo, caminho);
        if (operacao == null) {
            return List.of("rota fora do contrato");
        }
        JsonNode resposta = resolver(operacao.path("responses").path(Integer.toString(status)));
        if (resposta.isMissingNode()) {
            return List.of("status " + status + " não documentado");
        }
        List<String> violacoes = new ArrayList<>();
        resposta.path("headers").fieldNames().forEachRemaining(nome -> {
            if (cabecalhos.stream().noneMatch(nome::equalsIgnoreCase)) {
                violacoes.add("falta o cabeçalho " + nome);
            }
        });
        String midia = tipo == null ? "" : tipo.split(";")[0].trim();
        JsonNode schema = resposta.path("content").path(midia).path("schema");
        if (schema.isMissingNode()) {
            violacoes.add("tipo de conteúdo não documentado: " + midia);
            return violacoes;
        }
        String estrito = JSON.createObjectNode()
                .put("$ref", DOCUMENTO + schema.path("$ref").asText())
                .put("unevaluatedProperties", false)
                .toString();
        SCHEMAS.getSchema(estrito, InputFormat.JSON).validate(corpo, InputFormat.JSON)
                .forEach(erro -> violacoes.add(erro.getInstanceLocation() + ": " + erro.getMessage()));
        return violacoes;
    }

    private static JsonNode operacao(String metodo, String caminho) {
        for (Map.Entry<String, JsonNode> rota : CONTRATO.path("paths").properties()) {
            if (caminho.matches(rota.getKey().replaceAll("\\{[^/]+}", "[^/]+"))) {
                JsonNode operacao = rota.getValue().path(metodo.toLowerCase(Locale.ROOT));
                return operacao.isMissingNode() ? null : operacao;
            }
        }
        return null;
    }

    private static JsonNode resolver(JsonNode no) {
        return no.has("$ref") ? CONTRATO.at(no.path("$ref").asText().substring(1)) : no;
    }

    private static JsonNode carregar() {
        try (InputStream yaml = ContratoApi.class.getResourceAsStream("/contratos/videos.openapi.yaml")) {
            JsonNode contrato = new YAMLMapper().readTree(yaml);
            fecharAninhados(contrato.path("components").path("schemas"));
            return contrato;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Os objetos aninhados (itens da página, histórico, instruções de upload) também não aceitam campo extra. Só
     * onde há {@code $ref}: dentro do schema referido, quebraria quem o estende com {@code allOf}.
     */
    private static void fecharAninhados(JsonNode no) {
        for (Map.Entry<String, JsonNode> campo : no.properties()) {
            if ("items".equals(campo.getKey())) {
                fechar(campo.getValue());
            }
            if ("properties".equals(campo.getKey())) {
                campo.getValue().forEach(ContratoApi::fechar);
            }
            fecharAninhados(campo.getValue());
        }
        if (no.isArray()) {
            no.forEach(ContratoApi::fecharAninhados);
        }
    }

    private static void fechar(JsonNode subschema) {
        if (subschema.has("$ref")) {
            ((ObjectNode) subschema).put("unevaluatedProperties", false);
        }
    }
}
