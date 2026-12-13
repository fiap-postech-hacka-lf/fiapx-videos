package br.com.fiap.soat.fiapx.videos.application.video;

import br.com.fiap.soat.fiapx.videos.domain.video.MudancaStatus;
import br.com.fiap.soat.fiapx.videos.domain.video.StatusVideo;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

import java.util.Locale;

/** Métricas do domínio, que o dashboard da F9 usa. */
@Component
public class MetricasVideo {

    static final String TRANSICAO = "fiapx.videos.transicao";
    static final String EVENTO_IGNORADO = "fiapx.videos.evento_ignorado";
    static final String RESULTADO_TARDIO = "fiapx.videos.resultado_tardio";

    static final String RECONCILIACAO = "fiapx.videos.reconciliacao";

    private final MeterRegistry registry;

    public MetricasVideo(MeterRegistry registry) {
        this.registry = registry;
    }

    public void transicao(MudancaStatus mudanca) {
        registry.counter(TRANSICAO,
                "de", mudanca.de() == null ? "NENHUM" : mudanca.de().name(),
                "para", mudanca.para().name(),
                "motivo", mudanca.motivo().nome()).increment();
    }

    /** @param prazo o status em que o vídeo venceu */
    public void reconciliacao(StatusVideo prazo) {
        registry.counter(RECONCILIACAO, "prazo", prazo.name()).increment();
    }

    public void resultadoTardio() {
        registry.counter(RESULTADO_TARDIO).increment();
    }

    public void eventoIgnorado(Enum<?> motivo) {
        eventoIgnorado(motivo.name().toLowerCase(Locale.ROOT));
    }

    public void eventoIgnorado(String motivo) {
        registry.counter(EVENTO_IGNORADO, "motivo", motivo).increment();
    }
}
