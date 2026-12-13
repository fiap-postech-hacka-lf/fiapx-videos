package br.com.fiap.soat.fiapx.videos.adapters.in.agendamento;

import br.com.fiap.soat.fiapx.videos.application.video.ReconciliarVideosUseCase;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Dispara a reconciliação em todas as réplicas (F4-i). */
@Component
@ConditionalOnProperty(name = "fiapx.videos.agendamentos.enabled", havingValue = "true")
public class ReconciliacaoJob {

    private final ReconciliarVideosUseCase reconciliar;

    public ReconciliacaoJob(ReconciliarVideosUseCase reconciliar) {
        this.reconciliar = reconciliar;
    }

    @Scheduled(fixedDelayString = "${fiapx.videos.reconciliacao.intervalo}")
    public void executar() {
        reconciliar.executar();
    }
}
