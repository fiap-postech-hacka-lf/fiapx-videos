package br.com.fiap.soat.fiapx.videos.application.video;

import br.com.fiap.soat.fiapx.videos.application.mensageria.MensagemFactory;
import br.com.fiap.soat.fiapx.videos.application.mensageria.OutboxPort;
import br.com.fiap.soat.fiapx.videos.config.observability.Mdc;
import br.com.fiap.soat.fiapx.videos.domain.video.ParametrosVideo;
import br.com.fiap.soat.fiapx.videos.domain.video.Video;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** Monta os eventos do Vídeos e os grava no outbox, na transação de quem chama. */
@Component
public class EventosVideo {

    static final String DESTINO = "video-eventos";
    static final String PRONTO_PARA_PROCESSAR = "VideoProntoParaProcessar";
    static final String FALHOU = "VideoFalhou";

    /** Taxa de extração fixa (RP04). */
    private static final int FPS = 1;

    record VideoProntoParaProcessar(UUID videoId, String usuarioId, int tentativa, String chaveVideo,
                                    String formato, long tamanhoBytes, int fps) {
    }

    /** Sem o e-mail do dono: a Notificação o busca no Cognito (QD-03). */
    record VideoFalhou(UUID videoId, String usuarioId, String nomeArquivo, String codigoErro, int tentativa,
                       boolean reprocessavel, Instant falhouEm) {
    }

    private final MensagemFactory mensagens;
    private final OutboxPort outbox;
    private final ParametrosVideo parametros;

    public EventosVideo(MensagemFactory mensagens, OutboxPort outbox, ParametrosVideo parametros) {
        this.mensagens = mensagens;
        this.outbox = outbox;
        this.parametros = parametros;
    }

    /** O correlationId é o da requisição que iniciou a tentativa, guardado no vídeo. */
    public void prontoParaProcessar(Video video) {
        VideoProntoParaProcessar payload = new VideoProntoParaProcessar(video.getId(), video.getUsuarioId(),
                video.getTentativa(), video.getChaveVideo(), video.getFormato().extensao(),
                video.getTamanho().bytes(), FPS);
        registrar(PRONTO_PARA_PROCESSAR, video, payload);
    }

    /** O {@code falhouEm} é o instante da transição, e o {@code reprocessavel} é decidido aqui (HS-10). */
    public void falhou(Video video) {
        Instant falhouEm = video.getAtualizadoEm();
        registrar(FALHOU, video, new VideoFalhou(video.getId(), video.getUsuarioId(), video.getNomeArquivo().valor(),
                video.getCodigoErro().name(), video.getTentativa(), video.reprocessavel(falhouEm, parametros),
                falhouEm));
    }

    private void registrar(String tipo, Video video, Object payload) {
        try (var ignored = Mdc.abrir(Map.of(Mdc.CORRELATION_ID, video.getCorrelationId()))) {
            outbox.registrar(DESTINO, mensagens.criar(tipo, 1, video.getId(), payload));
        }
    }
}
