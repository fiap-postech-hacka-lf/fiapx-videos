package br.com.fiap.soat.fiapx.videos.application.video;

import br.com.fiap.soat.fiapx.videos.application.video.port.VideoRepositoryPort;
import br.com.fiap.soat.fiapx.videos.config.observability.Mdc;
import br.com.fiap.soat.fiapx.videos.domain.video.Origem;
import br.com.fiap.soat.fiapx.videos.domain.video.ResultadoTransicao;
import br.com.fiap.soat.fiapx.videos.domain.video.TamanhoArquivo;
import br.com.fiap.soat.fiapx.videos.domain.video.Video;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * O arquivo original chegou: AGUARDANDO_UPLOAD → NA_FILA (T2). A idempotência é a guarda de estado, e não a
 * {@code mensagem_processada}: o aviso do S3 não tem messageId nosso.
 */
@Slf4j
@Service
public class ConfirmarUploadUseCase {

    /**
     * @param usuarioId    e {@code videoId}: os da chave do objeto
     * @param tamanhoBytes o tamanho real do objeto
     */
    public record UploadConcluido(UUID videoId, String usuarioId, String chave, long tamanhoBytes) {
    }

    private final VideoRepositoryPort videos;
    private final EventosVideo eventos;
    private final MetricasVideo metricas;
    private final TransactionTemplate transacao;
    private final Clock clock;

    public ConfirmarUploadUseCase(VideoRepositoryPort videos, EventosVideo eventos, MetricasVideo metricas,
                                  TransactionTemplate transacao, Clock clock) {
        this.videos = videos;
        this.eventos = eventos;
        this.metricas = metricas;
        this.transacao = transacao;
        this.clock = clock;
    }

    /** Quem perde o lock otimista relê e reaplica a regra uma vez; a segunda falha devolve a mensagem à fila. */
    public void executar(UploadConcluido upload) {
        try (var ignored = Mdc.abrir(Map.of(Mdc.VIDEO_ID, upload.videoId()))) {
            try {
                aplicar(upload);
            } catch (OptimisticLockingFailureException e) {
                aplicar(upload);
            }
        }
    }

    private void aplicar(UploadConcluido upload) {
        transacao.executeWithoutResult(status -> {
            Optional<Video> encontrado = videos.buscarPorId(upload.videoId())
                    .filter(v -> v.getUsuarioId().equals(upload.usuarioId())
                            && v.getChaveVideo().equals(upload.chave()));
            if (encontrado.isEmpty()) {
                metricas.eventoIgnorado("sem_video");
                log.atWarn().addKeyValue("event", "upload_ignorado").addKeyValue("motivo", "sem_video")
                        .addKeyValue("chave", upload.chave()).log("Objeto sem vídeo correspondente");
                return;
            }
            confirmar(encontrado.get(), upload.tamanhoBytes());
        });
    }

    private void confirmar(Video video, long tamanhoBytes) {
        try (var ignored = Mdc.abrir(Map.of(Mdc.CORRELATION_ID, video.getCorrelationId()))) {
            Origem origem = new Origem(video.getCorrelationId(), null, clock.instant());
            switch (video.confirmarUpload(new TamanhoArquivo(tamanhoBytes), origem)) {
                case ResultadoTransicao.Aplicada aplicada -> {
                    Video salvo = videos.salvar(video);
                    videos.registrarMudanca(salvo.getId(), aplicada.mudanca());
                    eventos.prontoParaProcessar(salvo);
                    metricas.transicao(aplicada.mudanca());
                    log.atInfo().addKeyValue("event", "upload_confirmado").log("Vídeo na fila de processamento");
                }
                case ResultadoTransicao.Ignorada ignorada -> {
                    metricas.eventoIgnorado(ignorada.motivo());
                    log.atInfo().addKeyValue("event", "upload_ignorado")
                            .addKeyValue("motivo", ignorada.motivo()).log("Aviso de upload sem efeito");
                }
            }
        }
    }
}
