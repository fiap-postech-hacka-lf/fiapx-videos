package br.com.fiap.soat.fiapx.videos.adapters.in.agendamento;

import br.com.fiap.soat.fiapx.videos.application.mensageria.LimpezaMensageriaPort;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/** De hora em hora, apaga o outbox publicado e a idempotência antigos. É um delete repetível: roda sem lock. */
@Slf4j
@Component
@ConditionalOnProperty(name = "fiapx.videos.agendamentos.enabled", havingValue = "true")
public class LimpezaMensageriaJob {

    private final LimpezaMensageriaPort limpeza;
    private final Duration retencao;
    private final Clock clock;

    public LimpezaMensageriaJob(LimpezaMensageriaPort limpeza,
                                @Value("${fiapx.videos.limpeza.retencao-mensageria}") Duration retencao,
                                Clock clock) {
        this.limpeza = limpeza;
        this.retencao = retencao;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "PT1H")
    public void executar() {
        Instant corte = clock.instant().minus(retencao);
        int publicadas = limpeza.apagarPublicadasAntesDe(corte);
        int processadas = limpeza.apagarProcessadasAntesDe(corte);
        if (publicadas + processadas > 0) {
            log.atInfo().addKeyValue("event", "mensageria_limpa").addKeyValue("outbox", publicadas)
                    .addKeyValue("processadas", processadas).log("Registros antigos da mensageria apagados");
        }
    }
}
