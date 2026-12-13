package br.com.fiap.soat.fiapx.videos.support;

import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.localstack.LocalStackContainer;
import org.testcontainers.containers.localstack.LocalStackContainer.Service;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.awscore.client.builder.AwsClientBuilder;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.QueueAttributeName;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Base dos testes de integracao. Os containers sao estaticos e iniciados uma vez por JVM
 * (reaproveitados por todas as classes de teste), para o build ficar abaixo de ~3 min.
 * <p>
 * Todas as subclasses compartilham <b>um</b> contexto Spring: nao declare {@code @SpringBootTest},
 * {@code @Import}, {@code @TestPropertySource} ou {@code @MockitoBean} nelas. Com dois contextos em cache,
 * o consumidor e o OutboxPublisher de um roubariam mensagens e linhas da outbox do outro.
 * Componentes de teste vao em {@link ComponentesDeTeste}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(ComponentesDeTeste.class)
public abstract class IntegracaoTest {

    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17-alpine"))
                    .withDatabaseName("videos_test")
                    .withUsername("postgres")
                    .withPassword("postgres");

    /** Ultima tag 4.x (edicao community, sem LOCALSTACK_AUTH_TOKEN). */
    static final LocalStackContainer LOCALSTACK =
            new LocalStackContainer(DockerImageName.parse("localstack/localstack:4.14.0"))
                    .withServices(Service.S3, Service.SNS, Service.SQS)
                    // Ligada, o S3 confere a assinatura das URLs pré-assinadas, como na AWS
                    .withEnv("S3_SKIP_SIGNATURE_VALIDATION", "0");

    protected static final SqsClient SQS;
    protected static final SnsClient SNS;
    protected static final S3Client S3;
    protected static final String BUCKET = "fiapx-videos-000000000000";
    protected static final Mensageria MENSAGERIA;
    protected static final Uploads UPLOADS;

    static {
        POSTGRES.start();
        LOCALSTACK.start();
        SQS = configurar(SqsClient.builder()).build();
        SNS = configurar(SnsClient.builder()).build();
        MENSAGERIA = Mensageria.criar();
        S3 = configurar(S3Client.builder()).forcePathStyle(true).build();
        UPLOADS = Uploads.criar();
    }

    @DynamicPropertySource
    static void registrarPropriedades(DynamicPropertyRegistry registry) {
        String chavePublica = JwtTestTokens.arquivoDaChavePublica().toUri().toString();
        registry.add("app.seguranca.issuer", () -> JwtTestTokens.ISSUER);
        registry.add("app.seguranca.client-ids", () -> JwtTestTokens.CLIENT_ID);
        registry.add("app.seguranca.public-key-location", () -> chavePublica);
        registry.add("app.aws.endpoint", () -> LOCALSTACK.getEndpoint().toString());
        registry.add("app.aws.region", LOCALSTACK::getRegion);
        registry.add("app.aws.access-key-id", LOCALSTACK::getAccessKey);
        registry.add("app.aws.secret-access-key", LOCALSTACK::getSecretKey);
        registry.add("app.messaging.consumidor.enabled", () -> "true");
        registry.add("app.messaging.consumidor.filas", MENSAGERIA::filaEntrada);
        registry.add("app.messaging.consumidor.espera-segundos", () -> "1");
        // Mensagem que falhou volta em 2 s (e nao em 30 s), para nao segurar a fila entre um teste e outro
        registry.add("app.messaging.consumidor.visibilidade-segundos", () -> "2");
        // Duas, como no serviço: a dos resultados e a dos uploads
        registry.add("app.messaging.dlqs", () -> MENSAGERIA.dlq() + "," + UPLOADS.dlq());
        registry.add("app.messaging.destinos.teste-eventos", MENSAGERIA::topicoEventos);
        registry.add("app.messaging.destinos.teste-fila", MENSAGERIA::filaDireta);
        registry.add("app.messaging.destinos.teste-quebrado", MENSAGERIA::topicoInexistente);
        registry.add("fiapx.videos.bucket", () -> BUCKET);
        registry.add("fiapx.videos.fila-uploads", UPLOADS::fila);
        registry.add("fiapx.videos.uploads.visibilidade-segundos", () -> "2");
        registry.add("app.messaging.destinos.video-eventos", UPLOADS::topicoVideoEventos);
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    /** Fila criada na hora, para testes que precisam de uma fila so deles. */
    protected static String criarFila(String prefixo) {
        return SQS.createQueue(r -> r.queueName("videos-teste-" + prefixo + "-" + UUID.randomUUID()))
                .queueUrl();
    }

    /** Mensagens visiveis + em voo (recebidas e ainda nao apagadas). */
    protected static int mensagensNaFila(String url) {
        Map<QueueAttributeName, String> atributos = SQS.getQueueAttributes(r -> r.queueUrl(url).attributeNames(
                QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES,
                QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES_NOT_VISIBLE)).attributes();
        return Integer.parseInt(atributos.get(QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES))
                + Integer.parseInt(atributos.get(QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES_NOT_VISIBLE));
    }

    /** Mensagens recebidas e ainda nao apagadas (esperando o visibility timeout). */
    protected static int mensagensEmVoo(String url) {
        return Integer.parseInt(SQS.getQueueAttributes(r -> r.queueUrl(url)
                        .attributeNames(QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES_NOT_VISIBLE))
                .attributes().get(QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES_NOT_VISIBLE));
    }

    /** Recebe (e apaga) as mensagens disponiveis na fila, com os atributos de mensagem. */
    protected static List<Message> receber(String url) {
        List<Message> mensagens = SQS.receiveMessage(r -> r.queueUrl(url)
                .maxNumberOfMessages(10).waitTimeSeconds(1).messageAttributeNames("All")).messages();
        mensagens.forEach(m -> SQS.deleteMessage(r -> r.queueUrl(url).receiptHandle(m.receiptHandle())));
        return mensagens;
    }

    private static <B extends AwsClientBuilder<B, ?>> B configurar(B builder) {
        return builder.endpointOverride(LOCALSTACK.getEndpoint())
                .region(Region.of(LOCALSTACK.getRegion()))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(LOCALSTACK.getAccessKey(), LOCALSTACK.getSecretKey())));
    }

    /**
     * Recursos de mensageria do contexto compartilhado. {@code filaEntrada} e consumida pelo SqsConsumidor
     * da aplicacao; {@code filaAssinante} recebe (raw) o que e publicado em {@code topicoEventos}.
     */
    public record Mensageria(String filaEntrada, String topicoEventos, String filaAssinante,
                             String filaDireta, String dlq, String topicoInexistente) {

        static Mensageria criar() {
            String filaEntrada = SQS.createQueue(r -> r.queueName("videos-teste-entrada")).queueUrl();
            String filaAssinante = SQS.createQueue(r -> r.queueName("videos-teste-assinante")).queueUrl();
            String filaDireta = SQS.createQueue(r -> r.queueName("videos-teste-fila")).queueUrl();
            String dlq = SQS.createQueue(r -> r.queueName("videos-teste-dlq")).queueUrl();
            String topico = SNS.createTopic(r -> r.name("videos-teste-eventos")).topicArn();
            String arnAssinante = SQS.getQueueAttributes(r -> r.queueUrl(filaAssinante)
                    .attributeNames(QueueAttributeName.QUEUE_ARN)).attributes().get(QueueAttributeName.QUEUE_ARN);
            SNS.subscribe(r -> r.topicArn(topico).protocol("sqs").endpoint(arnAssinante)
                    .attributes(Map.of("RawMessageDelivery", "true")));
            String inexistente = topico.substring(0, topico.lastIndexOf(':') + 1) + "videos-teste-inexistente";
            return new Mensageria(filaEntrada, topico, filaAssinante, filaDireta, dlq, inexistente);
        }
    }

    private static String arnDaFila(String url) {
        return SQS.getQueueAttributes(r -> r.queueUrl(url).attributeNames(QueueAttributeName.QUEUE_ARN))
                .attributes().get(QueueAttributeName.QUEUE_ARN);
    }

    /**
     * O caminho do upload e dos resultados, como no local/ do fiapx-infra: o bucket avisa a fila de uploads (com
     * DLQ) e a {@code filaProcessamento} assina o tópico de eventos do Vídeos com o filtro do Processador.
     */
    public record Uploads(String fila, String dlq, String topicoVideoEventos, String filaProcessamento,
                          String filaObservadora, String topicoProcessamentoEventos) {

        static Uploads criar() {
            String dlq = SQS.createQueue(r -> r.queueName("videos-teste-uploads-dlq")).queueUrl();
            String redrive = "{\"deadLetterTargetArn\":\"" + arnDaFila(dlq) + "\",\"maxReceiveCount\":\"3\"}";
            String fila = SQS.createQueue(r -> r.queueName("videos-teste-uploads")
                    .attributes(Map.of(QueueAttributeName.REDRIVE_POLICY, redrive))).queueUrl();

            S3.createBucket(r -> r.bucket(BUCKET));
            S3.putBucketNotificationConfiguration(r -> r.bucket(BUCKET).notificationConfiguration(n -> n
                    .queueConfigurations(q -> q.queueArn(arnDaFila(fila))
                            .eventsWithStrings("s3:ObjectCreated:*")
                            .filter(f -> f.key(k -> k.filterRules(rule -> rule.name("prefix").value("videos/")))))));

            String topico = SNS.createTopic(r -> r.name("videos-teste-video-eventos")).topicArn();
            String processamento = SQS.createQueue(r -> r.queueName("videos-teste-processamento")).queueUrl();
            SNS.subscribe(r -> r.topicArn(topico).protocol("sqs").endpoint(arnDaFila(processamento))
                    .attributes(Map.of("RawMessageDelivery", "true",
                            "FilterPolicy", "{\"type\":[\"VideoProntoParaProcessar\"]}")));
            // Sem filtro: o BDD observa por aqui tudo o que o Vídeos publica
            String observadora = SQS.createQueue(r -> r.queueName("videos-teste-observadora")).queueUrl();
            SNS.subscribe(r -> r.topicArn(topico).protocol("sqs").endpoint(arnDaFila(observadora))
                    .attributes(Map.of("RawMessageDelivery", "true")));

            // Onde o Processador simulado publica; a fila de resultados assina com o filtro do local/
            String resultados = SNS.createTopic(r -> r.name("videos-teste-processamento-eventos")).topicArn();
            SNS.subscribe(r -> r.topicArn(resultados).protocol("sqs").endpoint(arnDaFila(MENSAGERIA.filaEntrada()))
                    .attributes(Map.of("RawMessageDelivery", "true", "FilterPolicy", "{\"type\":[\"ProcessamentoIniciado\","
                            + "\"ProcessamentoConcluido\",\"ProcessamentoFalhou\"]}")));
            return new Uploads(fila, dlq, topico, processamento, observadora, resultados);
        }
    }
}
