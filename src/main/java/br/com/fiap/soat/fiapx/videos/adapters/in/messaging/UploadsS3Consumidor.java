package br.com.fiap.soat.fiapx.videos.adapters.in.messaging;

import br.com.fiap.soat.fiapx.videos.adapters.out.messaging.DestinosMensageria;
import br.com.fiap.soat.fiapx.videos.application.video.ConfirmarUploadUseCase;
import br.com.fiap.soat.fiapx.videos.application.video.ConfirmarUploadUseCase.UploadConcluido;
import br.com.fiap.soat.fiapx.videos.application.video.MetricasVideo;
import br.com.fiap.soat.fiapx.videos.domain.video.ChavesArmazenamento;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.Message;

import java.time.Duration;

/**
 * Consome o {@code ObjectCreated} que o S3 entrega direto na fila de uploads (F4-e). É separado do
 * {@link SqsConsumidor}, que só entende o envelope do FIAP X. Sucesso ou objeto a ignorar apaga a mensagem;
 * exceção a deixa voltar, até a fila mandá-la para a DLQ.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.messaging.consumidor.enabled", havingValue = "true")
public class UploadsS3Consumidor implements SmartLifecycle {

    private static final int MAXIMO_POR_RECEBIMENTO = 10;

    private final SqsClient sqs;
    private final S3EventoMapper mapper;
    private final ConfirmarUploadUseCase confirmarUpload;
    private final MetricasVideo metricas;
    private final String fila;
    private final int esperaSegundos;
    private final int visibilidadeSegundos;
    private volatile boolean rodando;
    private Thread laco;

    public UploadsS3Consumidor(SqsClient sqs, S3EventoMapper mapper, ConfirmarUploadUseCase confirmarUpload,
                               MetricasVideo metricas,
                               @Value("${fiapx.videos.fila-uploads}") String fila,
                               @Value("${app.messaging.consumidor.espera-segundos:20}") int esperaSegundos,
                               @Value("${fiapx.videos.uploads.visibilidade-segundos:60}") int visibilidadeSegundos) {
        if (fila.isBlank()) {
            throw new IllegalStateException("fiapx.videos.fila-uploads é obrigatória (VIDEOS_FILA_UPLOADS)");
        }
        this.sqs = sqs;
        this.mapper = mapper;
        this.confirmarUpload = confirmarUpload;
        this.metricas = metricas;
        this.fila = fila;
        this.esperaSegundos = esperaSegundos;
        this.visibilidadeSegundos = visibilidadeSegundos;
    }

    @Override
    public synchronized void start() {
        rodando = true;
        laco = Thread.ofVirtual().name("sqs-" + DestinosMensageria.nomeDaFila(fila)).start(this::consumir);
        log.atInfo().addKeyValue("event", "consumidor_iniciado")
                .addKeyValue("filas", DestinosMensageria.nomeDaFila(fila))
                .log("Consumidor de uploads iniciado");
    }

    /** Espera o lote atual terminar; o long polling acaba em até {@code espera-segundos}. */
    @Override
    public synchronized void stop() {
        rodando = false;
        if (laco == null) {
            return;
        }
        try {
            if (!laco.join(Duration.ofSeconds(esperaSegundos + 5L))) {
                laco.interrupt();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        laco = null;
    }

    @Override
    public boolean isRunning() {
        return rodando;
    }

    private void consumir() {
        while (rodando) {
            try {
                sqs.receiveMessage(r -> r.queueUrl(fila)
                                .waitTimeSeconds(esperaSegundos)
                                .maxNumberOfMessages(MAXIMO_POR_RECEBIMENTO)
                                .visibilityTimeout(visibilidadeSegundos))
                        .messages()
                        .forEach(this::tratar);
            } catch (RuntimeException e) {
                if (rodando) {
                    log.atWarn().addKeyValue("event", "sqs_receive_falhou")
                            .addKeyValue("fila", DestinosMensageria.nomeDaFila(fila))
                            .addKeyValue("erro", e.getMessage())
                            .log("Falha ao buscar mensagens; nova tentativa em {}", SqsConsumidor.PAUSA_APOS_ERRO);
                    pausar();
                }
            }
        }
    }

    /** Não registra o corpo: ele é da AWS e traz o IP de quem enviou. */
    private void tratar(Message mensagem) {
        try {
            mapper.objetosCriados(mensagem.body()).forEach(this::confirmar);
            sqs.deleteMessage(r -> r.queueUrl(fila).receiptHandle(mensagem.receiptHandle()));
        } catch (RuntimeException e) {
            log.atError().addKeyValue("event", "mensagem_falhou")
                    .addKeyValue("fila", DestinosMensageria.nomeDaFila(fila))
                    .addKeyValue("sqsMessageId", mensagem.messageId())
                    .setCause(e)
                    .log("Falha ao tratar o aviso de upload; a mensagem volta para a fila");
        }
    }

    private void confirmar(S3EventoMapper.ObjetoCriado objeto) {
        ChavesArmazenamento.analisar(objeto.chave()).ifPresentOrElse(
                chave -> confirmarUpload.executar(new UploadConcluido(chave.videoId(), chave.usuarioId(),
                        objeto.chave(), objeto.tamanhoBytes())),
                () -> {
                    metricas.eventoIgnorado("chave_invalida");
                    log.atWarn().addKeyValue("event", "upload_ignorado").addKeyValue("motivo", "chave_invalida")
                            .addKeyValue("chave", objeto.chave()).log("Chave fora do padrão");
                });
    }

    private void pausar() {
        try {
            Thread.sleep(SqsConsumidor.PAUSA_APOS_ERRO);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            rodando = false;
        }
    }
}
