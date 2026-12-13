package br.com.fiap.soat.fiapx.videos.application.video;

import br.com.fiap.soat.fiapx.videos.application.video.ConfirmarUploadUseCase.UploadConcluido;
import br.com.fiap.soat.fiapx.videos.application.video.port.VideoRepositoryPort;
import br.com.fiap.soat.fiapx.videos.domain.video.NomeArquivo;
import br.com.fiap.soat.fiapx.videos.domain.video.TamanhoArquivo;
import br.com.fiap.soat.fiapx.videos.domain.video.Video;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ConfirmarUploadUseCaseTest {

    private final VideoRepositoryPort videos = mock(VideoRepositoryPort.class);
    private final EventosVideo eventos = mock(EventosVideo.class);
    private final ConfirmarUploadUseCase useCase = new ConfirmarUploadUseCase(videos, eventos,
            new MetricasVideo(new SimpleMeterRegistry()),
            new TransactionTemplate(mock(PlatformTransactionManager.class)), Clock.systemUTC());

    private final UUID id = UUID.randomUUID();

    @Test
    void quemPerdeOLockRelereReaplicaUmaVez() {
        when(videos.buscarPorId(id)).thenAnswer(chamada -> Optional.of(video()));
        when(videos.salvar(any()))
                .thenThrow(new OptimisticLockingFailureException("outro escreveu"))
                .thenAnswer(chamada -> chamada.getArgument(0));

        useCase.executar(aviso("usuario-1"));

        verify(videos, times(2)).buscarPorId(id);
        verify(eventos).prontoParaProcessar(any());
    }

    @Test
    void segundaPerdaDevolveAMensagemAFila() {
        when(videos.buscarPorId(id)).thenAnswer(chamada -> Optional.of(video()));
        when(videos.salvar(any())).thenThrow(new OptimisticLockingFailureException("outro escreveu"));
        UploadConcluido aviso = aviso("usuario-1");

        assertThatThrownBy(() -> useCase.executar(aviso)).isInstanceOf(OptimisticLockingFailureException.class);
    }

    @Test
    void chaveDeOutroUsuarioNaoMudaOVideo() {
        when(videos.buscarPorId(id)).thenAnswer(chamada -> Optional.of(video()));

        useCase.executar(aviso("intruso"));

        verify(videos, never()).salvar(any());
    }

    private Video video() {
        return Video.criar(id, "usuario-1", new NomeArquivo("aula.mp4"), new TamanhoArquivo(10), "corr",
                Instant.now()).video();
    }

    private UploadConcluido aviso(String usuarioId) {
        return new UploadConcluido(id, usuarioId, "videos/" + usuarioId + "/" + id + "/original.mp4", 10);
    }
}
