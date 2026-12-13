package br.com.fiap.soat.fiapx.videos.adapters.in.agendamento;

import br.com.fiap.soat.fiapx.videos.application.video.ReconciliarVideosUseCase;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class ReconciliacaoJobTest {

    @Test
    void oJobChamaOCasoDeUso() {
        ReconciliarVideosUseCase reconciliar = mock(ReconciliarVideosUseCase.class);

        new ReconciliacaoJob(reconciliar).executar();

        verify(reconciliar).executar();
    }

    @Test
    void loteSemTamanhoEhRecusadoNaPartida() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new ReconciliarVideosUseCase(null, null, null, null, null, null, 0));
    }
}
