package br.com.fiap.soat.fiapx.videos.adapters.in.messaging;

import br.com.fiap.soat.fiapx.videos.application.video.ConfirmarUploadUseCase;
import br.com.fiap.soat.fiapx.videos.application.video.MetricasVideo;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageResponse;

import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** O que o UploadIT não alcança: configuração ausente, falha ao buscar e parada. */
class UploadsS3ConsumidorTest {

    private final SqsClient sqs = mock(SqsClient.class);

    @Test
    void semAFilaNaoSobe() {
        assertThatThrownBy(() -> consumidor("")).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("VIDEOS_FILA_UPLOADS");
    }

    @Test
    void falhaAoBuscarPausaEAParadaEncerraOLaco() {
        when(sqs.receiveMessage(any(Consumer.class))).thenThrow(new IllegalStateException("sem fila"))
                .thenReturn(ReceiveMessageResponse.builder().build());
        UploadsS3Consumidor consumidor = consumidor("http://fila/uploads");

        consumidor.start();
        verify(sqs, timeout(10_000).atLeast(2))
                .receiveMessage(ArgumentMatchers.<Consumer<ReceiveMessageRequest.Builder>>any());
        consumidor.stop();

        assertThat(consumidor.isRunning()).isFalse();
    }

    private UploadsS3Consumidor consumidor(String fila) {
        return new UploadsS3Consumidor(sqs, mock(S3EventoMapper.class), mock(ConfirmarUploadUseCase.class),
                mock(MetricasVideo.class), fila, 1, 30);
    }
}
