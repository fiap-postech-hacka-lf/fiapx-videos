package br.com.fiap.soat.fiapx.videos.application.video;

import br.com.fiap.soat.fiapx.videos.application.video.port.VideoRepositoryPort;
import br.com.fiap.soat.fiapx.videos.domain.video.CodigoErro;
import br.com.fiap.soat.fiapx.videos.domain.video.EventoAPublicar;
import br.com.fiap.soat.fiapx.videos.domain.video.MotivoIgnorado;
import br.com.fiap.soat.fiapx.videos.domain.video.Origem;
import br.com.fiap.soat.fiapx.videos.domain.video.ResultadoProcessamento;
import br.com.fiap.soat.fiapx.videos.domain.video.ResultadoTransicao;
import br.com.fiap.soat.fiapx.videos.domain.video.Video;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;

/**
 * Aplica ao vídeo o que o Processador avisou (T3, T4 e T5). Roda na transação de quem recebe a mensagem, junto
 * com o registro do {@code messageId}; o que não se aplica ao estado atual é ignorado.
 */
@Slf4j
@Service
public class AplicarResultadoUseCase {

    private final VideoRepositoryPort videos;
    private final EventosVideo eventos;
    private final MetricasVideo metricas;
    private final Clock clock;

    public AplicarResultadoUseCase(VideoRepositoryPort videos, EventosVideo eventos, MetricasVideo metricas,
                                   Clock clock) {
        this.videos = videos;
        this.eventos = eventos;
        this.metricas = metricas;
        this.clock = clock;
    }

    @Transactional
    public void iniciado(UUID videoId, int tentativa, UUID messageId) {
        aplicar(videoId, messageId, (video, origem) -> video.iniciarProcessamento(tentativa, origem));
    }

    @Transactional
    public void concluido(UUID videoId, int tentativa, ResultadoProcessamento resultado, UUID messageId) {
        aplicar(videoId, messageId, (video, origem) -> video.concluir(tentativa, resultado, origem));
    }

    @Transactional
    public void falhou(UUID videoId, int tentativa, CodigoErro codigo, UUID messageId) {
        aplicar(videoId, messageId, (video, origem) -> video.falhar(tentativa, codigo, origem));
    }

    private void aplicar(UUID videoId, UUID messageId, BiFunction<Video, Origem, ResultadoTransicao> gatilho) {
        Optional<Video> encontrado = videos.buscarPorId(videoId);
        if (encontrado.isEmpty()) {
            metricas.eventoIgnorado("sem_video");
            log.atWarn().addKeyValue("event", "resultado_ignorado").addKeyValue("motivo", "sem_video")
                    .log("Resultado de um vídeo que não existe");
            return;
        }
        Video video = encontrado.get();
        // O correlationId é o da tentativa, guardado no vídeo (eventos.md, seção 3)
        Origem origem = new Origem(video.getCorrelationId(), messageId, clock.instant());
        switch (gatilho.apply(video, origem)) {
            case ResultadoTransicao.Aplicada aplicada -> {
                Video salvo = videos.salvar(video);
                videos.registrarMudanca(salvo.getId(), aplicada.mudanca());
                if (aplicada.evento().filter(EventoAPublicar.VIDEO_FALHOU::equals).isPresent()) {
                    eventos.falhou(salvo);
                }
                metricas.transicao(aplicada.mudanca());
                log.atInfo().addKeyValue("event", "resultado_aplicado")
                        .addKeyValue("status", salvo.getStatus()).log("Resultado do processamento aplicado");
            }
            case ResultadoTransicao.Ignorada ignorada -> ignorar(ignorada.motivo());
        }
    }

    private void ignorar(MotivoIgnorado motivo) {
        if (motivo == MotivoIgnorado.RESULTADO_TARDIO) {
            metricas.resultadoTardio();
            log.atWarn().addKeyValue("event", "resultado_tardio")
                    .log("Vídeo concluído pelo Processador depois de já ter falhado; resultado ignorado");
            return;
        }
        metricas.eventoIgnorado(motivo);
        log.atInfo().addKeyValue("event", "resultado_ignorado").addKeyValue("motivo", motivo)
                .log("Resultado sem efeito no estado atual");
    }
}
