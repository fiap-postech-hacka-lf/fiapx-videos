package br.com.fiap.soat.fiapx.videos.application.video;

import br.com.fiap.soat.fiapx.videos.application.video.port.ArmazenamentoPort;
import br.com.fiap.soat.fiapx.videos.application.video.port.ArmazenamentoPort.InstrucoesUpload;
import br.com.fiap.soat.fiapx.videos.application.video.port.UsuarioAutenticadoPort;
import br.com.fiap.soat.fiapx.videos.application.video.port.VideoRepositoryPort;
import br.com.fiap.soat.fiapx.videos.config.observability.Mdc;
import br.com.fiap.soat.fiapx.videos.domain.exception.LimiteEmAndamentoException;
import br.com.fiap.soat.fiapx.videos.domain.video.NomeArquivo;
import br.com.fiap.soat.fiapx.videos.domain.video.ParametrosVideo;
import br.com.fiap.soat.fiapx.videos.domain.video.TamanhoArquivo;
import br.com.fiap.soat.fiapx.videos.domain.video.Video;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Map;
import java.util.UUID;

/** Cria o vídeo em AGUARDANDO_UPLOAD (T1) e emite a URL de envio. */
@Slf4j
@Service
public class SolicitarUploadUseCase {

    public record UploadEmitido(Video video, InstrucoesUpload upload) {
    }

    private final VideoRepositoryPort videos;
    private final ArmazenamentoPort armazenamento;
    private final UsuarioAutenticadoPort usuarioAutenticado;
    private final ParametrosVideo parametros;
    private final MetricasVideo metricas;
    private final Clock clock;

    public SolicitarUploadUseCase(VideoRepositoryPort videos, ArmazenamentoPort armazenamento,
                                  UsuarioAutenticadoPort usuarioAutenticado, ParametrosVideo parametros,
                                  MetricasVideo metricas, Clock clock) {
        this.videos = videos;
        this.armazenamento = armazenamento;
        this.usuarioAutenticado = usuarioAutenticado;
        this.parametros = parametros;
        this.metricas = metricas;
        this.clock = clock;
    }

    /**
     * As recusas seguem a ordem do contrato: formato, tamanho e limite. A URL é emitida dentro da transação
     * porque é só uma assinatura local; se o commit falhar, ela não chega a ser devolvida.
     */
    @Transactional
    public UploadEmitido executar(String nomeArquivo, long tamanhoBytes) {
        NomeArquivo nome = new NomeArquivo(nomeArquivo);
        nome.formato();
        TamanhoArquivo tamanho = new TamanhoArquivo(tamanhoBytes);

        String usuarioId = usuarioAutenticado.usuarioId();
        videos.travarUsuario(usuarioId);
        if (videos.contarEmAndamento(usuarioId) >= parametros.limiteEmAndamento()) {
            throw new LimiteEmAndamentoException("Você já tem " + parametros.limiteEmAndamento()
                    + " vídeos em andamento. Aguarde um deles terminar.");
        }

        Video.Criacao criacao = Video.criar(UUID.randomUUID(), usuarioId, nome, tamanho, Mdc.correlationId(),
                clock.instant());
        Video video = videos.salvar(criacao.video());
        videos.registrarMudanca(video.getId(), criacao.mudanca());
        InstrucoesUpload upload = armazenamento.emitirUpload(video.getChaveVideo(), video.getFormato(), tamanho);

        metricas.transicao(criacao.mudanca());
        try (var ignored = Mdc.abrir(Map.of(Mdc.VIDEO_ID, video.getId()))) {
            log.atInfo().addKeyValue("event", "upload_solicitado").log("Upload solicitado");
        }
        return new UploadEmitido(video, upload);
    }
}
