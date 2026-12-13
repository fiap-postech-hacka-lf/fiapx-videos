package br.com.fiap.soat.fiapx.videos.application.video;

import br.com.fiap.soat.fiapx.videos.application.video.port.UsuarioAutenticadoPort;
import br.com.fiap.soat.fiapx.videos.application.video.port.VideoRepositoryPort;
import br.com.fiap.soat.fiapx.videos.application.video.port.VideoRepositoryPort.Pagina;
import br.com.fiap.soat.fiapx.videos.domain.video.MudancaStatus;
import br.com.fiap.soat.fiapx.videos.domain.video.Video;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Lista e detalhe dos vídeos de quem está autenticado. */
@Service
public class ConsultarVideosUseCase {

    public record Detalhe(Video video, List<MudancaStatus> historico) {
    }

    private final VideoRepositoryPort videos;
    private final VideosDoDono videosDoDono;
    private final UsuarioAutenticadoPort usuarioAutenticado;

    public ConsultarVideosUseCase(VideoRepositoryPort videos, VideosDoDono videosDoDono,
                                  UsuarioAutenticadoPort usuarioAutenticado) {
        this.videos = videos;
        this.videosDoDono = videosDoDono;
        this.usuarioAutenticado = usuarioAutenticado;
    }

    @Transactional(readOnly = true)
    public Pagina listar(int pagina, int tamanho) {
        return videos.listarDoDono(usuarioAutenticado.usuarioId(), pagina, tamanho);
    }

    @Transactional(readOnly = true)
    public Detalhe detalhar(String id) {
        Video video = videosDoDono.obter(id);
        return new Detalhe(video, videos.historico(video.getId()));
    }
}
