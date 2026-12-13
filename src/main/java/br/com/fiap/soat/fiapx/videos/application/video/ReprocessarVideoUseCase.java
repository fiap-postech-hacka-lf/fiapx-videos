package br.com.fiap.soat.fiapx.videos.application.video;

import br.com.fiap.soat.fiapx.videos.application.video.port.UsuarioAutenticadoPort;
import br.com.fiap.soat.fiapx.videos.application.video.port.VideoRepositoryPort;
import br.com.fiap.soat.fiapx.videos.config.observability.Mdc;
import br.com.fiap.soat.fiapx.videos.domain.video.Origem;
import br.com.fiap.soat.fiapx.videos.domain.video.ParametrosVideo;
import br.com.fiap.soat.fiapx.videos.domain.video.ResultadoTransicao;
import br.com.fiap.soat.fiapx.videos.domain.video.Video;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Map;

/** O dono pede outra tentativa de um vídeo que falhou (T9). */
@Slf4j
@Service
public class ReprocessarVideoUseCase {

    private final VideoRepositoryPort videos;
    private final VideosDoDono videosDoDono;
    private final UsuarioAutenticadoPort usuarioAutenticado;
    private final EventosVideo eventos;
    private final ParametrosVideo parametros;
    private final MetricasVideo metricas;
    private final Clock clock;

    public ReprocessarVideoUseCase(VideoRepositoryPort videos, VideosDoDono videosDoDono,
                                   UsuarioAutenticadoPort usuarioAutenticado, EventosVideo eventos,
                                   ParametrosVideo parametros, MetricasVideo metricas, Clock clock) {
        this.videos = videos;
        this.videosDoDono = videosDoDono;
        this.usuarioAutenticado = usuarioAutenticado;
        this.eventos = eventos;
        this.parametros = parametros;
        this.metricas = metricas;
        this.clock = clock;
    }

    /**
     * O usuário é travado antes da leitura do vídeo: de dois pedidos simultâneos, o segundo só lê depois do
     * commit do primeiro, já o encontra em NA_FILA e é recusado.
     */
    @Transactional
    public Video executar(String id) {
        String usuarioId = usuarioAutenticado.usuarioId();
        videos.travarUsuario(usuarioId);
        Video video = videosDoDono.obter(id);
        Origem origem = new Origem(Mdc.correlationId(), null, clock.instant());
        ResultadoTransicao resultado = video.reprocessar(videos.contarEmAndamento(usuarioId), origem, parametros);

        // Fora de FALHOU ou contra as regras, o domínio já lançou a exceção: aqui a transição foi aplicada
        ResultadoTransicao.Aplicada aplicada = (ResultadoTransicao.Aplicada) resultado;
        Video salvo = videos.salvar(video);
        videos.registrarMudanca(salvo.getId(), aplicada.mudanca());
        eventos.prontoParaProcessar(salvo);
        metricas.transicao(aplicada.mudanca());
        try (var ignored = Mdc.abrir(Map.of(Mdc.VIDEO_ID, salvo.getId()))) {
            log.atInfo().addKeyValue("event", "reprocessamento_solicitado")
                    .addKeyValue("tentativa", salvo.getTentativa()).log("Vídeo de volta à fila");
        }
        return salvo;
    }
}
