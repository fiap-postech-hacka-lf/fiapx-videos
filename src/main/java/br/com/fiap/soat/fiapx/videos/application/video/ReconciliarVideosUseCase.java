package br.com.fiap.soat.fiapx.videos.application.video;

import br.com.fiap.soat.fiapx.videos.application.video.port.VideoRepositoryPort;
import br.com.fiap.soat.fiapx.videos.config.observability.Mdc;
import br.com.fiap.soat.fiapx.videos.domain.video.MotivoMudanca;
import br.com.fiap.soat.fiapx.videos.domain.video.MudancaStatus;
import br.com.fiap.soat.fiapx.videos.domain.video.ParametrosVideo;
import br.com.fiap.soat.fiapx.videos.domain.video.StatusVideo;
import br.com.fiap.soat.fiapx.videos.domain.video.Video;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Aplica os prazos aos vídeos parados (T6, T7 e T8). A mudança é um {@code UPDATE} em lote que só pega o que
 * ainda está no status e vencido, pulando as linhas travadas por outra réplica: por isso roda em todas, sem lock
 * distribuído (F4-i). Cada lote é uma transação, com o histórico e o outbox dos mesmos vídeos.
 */
@Slf4j
@Service
public class ReconciliarVideosUseCase {

    private final VideoRepositoryPort videos;
    private final EventosVideo eventos;
    private final ParametrosVideo parametros;
    private final MetricasVideo metricas;
    private final TransactionTemplate transacao;
    private final Clock clock;
    private final int lote;

    public ReconciliarVideosUseCase(VideoRepositoryPort videos, EventosVideo eventos, ParametrosVideo parametros,
                                    MetricasVideo metricas, TransactionTemplate transacao, Clock clock,
                                    @Value("${fiapx.videos.reconciliacao.lote}") int lote) {
        if (lote < 1) {
            throw new IllegalArgumentException("fiapx.videos.reconciliacao.lote deve ser positivo");
        }
        this.videos = videos;
        this.eventos = eventos;
        this.parametros = parametros;
        this.metricas = metricas;
        this.transacao = transacao;
        this.clock = clock;
        this.lote = lote;
    }

    /** @return quantos vídeos mudaram de status */
    public int executar() {
        return expirar(StatusVideo.AGUARDANDO_UPLOAD, parametros.prazoUpload())
                + expirar(StatusVideo.NA_FILA, parametros.prazoFila())
                + expirar(StatusVideo.PROCESSANDO, parametros.prazoProcessamento());
    }

    private int expirar(StatusVideo de, Duration prazo) {
        int total = 0;
        int noLote;
        do {
            Instant agora = clock.instant();
            noLote = transacao.execute(status -> {
                List<UUID> ids = videos.expirarPorPrazo(de, agora.minus(prazo), agora, lote);
                ids.forEach(id -> registrar(id, de, agora));
                return ids.size();
            });
            total += noLote;
        } while (noLote > 0);

        if (total > 0) {
            log.atWarn().addKeyValue("event", "prazo_vencido").addKeyValue("status", de)
                    .addKeyValue("videos", total).log("Vídeos parados além do prazo");
        }
        return total;
    }

    /** O vídeo já está no status novo; faltam o histórico e, na falha, o evento. */
    private void registrar(UUID id, StatusVideo de, Instant agora) {
        Video video = videos.buscarPorId(id).orElseThrow();
        boolean uploadNaoChegou = de == StatusVideo.AGUARDANDO_UPLOAD;
        MudancaStatus mudanca = new MudancaStatus(de, video.getStatus(),
                uploadNaoChegou ? MotivoMudanca.UPLOAD_EXPIRADO : MotivoMudanca.PROCESSAMENTO_EXPIRADO,
                video.getCodigoErro(), video.getTentativa(), video.getCorrelationId(), null, agora);
        try (var ignored = Mdc.abrir(Map.of(Mdc.VIDEO_ID, id, Mdc.CORRELATION_ID, video.getCorrelationId()))) {
            videos.registrarMudanca(id, mudanca);
            if (video.getStatus() == StatusVideo.FALHOU) {
                eventos.falhou(video);
            }
            metricas.transicao(mudanca);
            metricas.reconciliacao(de);
            log.atInfo().addKeyValue("event", "video_expirado").addKeyValue("status", video.getStatus())
                    .log("Prazo vencido");
        }
    }
}
