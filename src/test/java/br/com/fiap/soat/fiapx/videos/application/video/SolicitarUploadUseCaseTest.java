package br.com.fiap.soat.fiapx.videos.application.video;

import br.com.fiap.soat.fiapx.videos.application.video.port.ArmazenamentoPort;
import br.com.fiap.soat.fiapx.videos.application.video.port.UsuarioAutenticadoPort;
import br.com.fiap.soat.fiapx.videos.application.video.port.VideoRepositoryPort;
import br.com.fiap.soat.fiapx.videos.domain.exception.FormatoNaoSuportadoException;
import br.com.fiap.soat.fiapx.videos.domain.exception.LimiteEmAndamentoException;
import br.com.fiap.soat.fiapx.videos.domain.exception.TamanhoExcedidoException;
import br.com.fiap.soat.fiapx.videos.domain.video.ParametrosVideo;
import br.com.fiap.soat.fiapx.videos.domain.video.StatusVideo;
import br.com.fiap.soat.fiapx.videos.domain.video.Video;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SolicitarUploadUseCaseTest {

    private static final long ACIMA_DO_LIMITE = 524_288_001L;

    private final VideoRepositoryPort videos = mock(VideoRepositoryPort.class);
    private final ArmazenamentoPort armazenamento = mock(ArmazenamentoPort.class);
    private final UsuarioAutenticadoPort usuario = mock(UsuarioAutenticadoPort.class);
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final SolicitarUploadUseCase useCase = new SolicitarUploadUseCase(videos, armazenamento, usuario,
            new ParametrosVideo(Duration.ofDays(7), Duration.ofHours(1), Duration.ofHours(2), Duration.ofHours(1),
                    10, Duration.ofHours(3)),
            new MetricasVideo(registry), Clock.fixed(Instant.parse("2026-12-13T12:00:00Z"), ZoneOffset.UTC));

    @BeforeEach
    void preparar() {
        when(usuario.usuarioId()).thenReturn("usuario-1");
        when(videos.salvar(any())).thenAnswer(chamada -> chamada.getArgument(0));
    }

    @Test
    void comNoveEmAndamentoAceitaEContaComOUsuarioTravado() {
        when(videos.contarEmAndamento("usuario-1")).thenReturn(9);

        Video video = useCase.executar("aula.MP4", 100).video();

        assertThat(video.getStatus()).isEqualTo(StatusVideo.AGUARDANDO_UPLOAD);
        assertThat(video.getUsuarioId()).isEqualTo("usuario-1");
        InOrder ordem = inOrder(videos, armazenamento);
        ordem.verify(videos).travarUsuario("usuario-1");
        ordem.verify(videos).contarEmAndamento("usuario-1");
        ordem.verify(videos).salvar(video);
        ordem.verify(armazenamento).emitirUpload(video.getChaveVideo(), video.getFormato(), video.getTamanho());
        assertThat(registry.get(MetricasVideo.TRANSICAO).tag("para", "AGUARDANDO_UPLOAD").counter().count())
                .isEqualTo(1);
    }

    @Test
    void comDezEmAndamentoRecusaSemCriar() {
        when(videos.contarEmAndamento("usuario-1")).thenReturn(10);

        assertThatThrownBy(() -> useCase.executar("aula.mp4", 100)).isInstanceOf(LimiteEmAndamentoException.class);

        verify(videos, never()).salvar(any());
        verifyNoInteractions(armazenamento);
    }

    @Test
    void formatoERecusadoAntesDoTamanhoEDoLimite() {
        when(videos.contarEmAndamento("usuario-1")).thenReturn(10);

        assertThatThrownBy(() -> useCase.executar("aula.wmv", ACIMA_DO_LIMITE))
                .isInstanceOf(FormatoNaoSuportadoException.class);
        assertThatThrownBy(() -> useCase.executar("aula.mp4", ACIMA_DO_LIMITE))
                .isInstanceOf(TamanhoExcedidoException.class);
        verifyNoInteractions(videos, armazenamento);
    }
}
