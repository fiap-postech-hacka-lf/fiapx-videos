package br.com.fiap.soat.fiapx.videos.application.video;

import br.com.fiap.soat.fiapx.videos.application.mensageria.MensagemFactory;
import br.com.fiap.soat.fiapx.videos.application.mensageria.OutboxPort;
import br.com.fiap.soat.fiapx.videos.config.observability.Mdc;
import br.com.fiap.soat.fiapx.videos.domain.video.Video;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;

/** Monta os eventos do Vídeos e os grava no outbox, na transação de quem chama. */
@Component
public class EventosVideo {

    static final String DESTINO = "video-eventos";
    static final String PRONTO_PARA_PROCESSAR = "VideoProntoParaProcessar";

    /** Taxa de extração fixa (RP04). */
    private static final int FPS = 1;

    record VideoProntoParaProcessar(UUID videoId, String usuarioId, int tentativa, String chaveVideo,
                                    String formato, long tamanhoBytes, int fps) {
    }

    private final MensagemFactory mensagens;
    private final OutboxPort outbox;

    public EventosVideo(MensagemFactory mensagens, OutboxPort outbox) {
        this.mensagens = mensagens;
        this.outbox = outbox;
    }

    /** O correlationId é o da requisição que iniciou a tentativa, guardado no vídeo. */
    public void prontoParaProcessar(Video video) {
        VideoProntoParaProcessar payload = new VideoProntoParaProcessar(video.getId(), video.getUsuarioId(),
                video.getTentativa(), video.getChaveVideo(), video.getFormato().extensao(),
                video.getTamanho().bytes(), FPS);
        try (var ignored = Mdc.abrir(Map.of(Mdc.CORRELATION_ID, video.getCorrelationId()))) {
            outbox.registrar(DESTINO, mensagens.criar(PRONTO_PARA_PROCESSAR, 1, video.getId(), payload));
        }
    }
}
