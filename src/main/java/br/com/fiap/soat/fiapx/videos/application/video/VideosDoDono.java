package br.com.fiap.soat.fiapx.videos.application.video;

import br.com.fiap.soat.fiapx.videos.application.video.port.UsuarioAutenticadoPort;
import br.com.fiap.soat.fiapx.videos.application.video.port.VideoRepositoryPort;
import br.com.fiap.soat.fiapx.videos.domain.exception.RecursoNaoEncontradoException;
import br.com.fiap.soat.fiapx.videos.domain.video.Video;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/**
 * O vídeo pedido por quem está autenticado. O de outro usuário não existe para ele (CA04.2), e um id que não é
 * UUID tem a mesma resposta, para não revelar o formato (TM-03).
 */
@Component
public class VideosDoDono {

    private final VideoRepositoryPort videos;
    private final UsuarioAutenticadoPort usuarioAutenticado;

    public VideosDoDono(VideoRepositoryPort videos, UsuarioAutenticadoPort usuarioAutenticado) {
        this.videos = videos;
        this.usuarioAutenticado = usuarioAutenticado;
    }

    public Video obter(String id) {
        return uuid(id)
                .flatMap(videoId -> videos.buscarDoDono(videoId, usuarioAutenticado.usuarioId()))
                .orElseThrow(() -> new RecursoNaoEncontradoException("VIDEO_NAO_ENCONTRADO", "Vídeo não encontrado."));
    }

    private static Optional<UUID> uuid(String id) {
        try {
            return Optional.of(UUID.fromString(id));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
