package br.com.fiap.soat.fiapx.videos.application.video;

import br.com.fiap.soat.fiapx.videos.application.video.port.ArmazenamentoPort;
import br.com.fiap.soat.fiapx.videos.application.video.port.ArmazenamentoPort.UrlAssinada;
import br.com.fiap.soat.fiapx.videos.config.observability.Mdc;
import br.com.fiap.soat.fiapx.videos.domain.video.ParametrosVideo;
import br.com.fiap.soat.fiapx.videos.domain.video.Video;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.Map;

/** Entrega a URL do pacote de frames. O vencimento é decidido pela data, sem consultar o S3 (HS-12). */
@Slf4j
@Service
public class ObterDownloadUseCase {

    private final VideosDoDono videosDoDono;
    private final ArmazenamentoPort armazenamento;
    private final ParametrosVideo parametros;
    private final Clock clock;

    public ObterDownloadUseCase(VideosDoDono videosDoDono, ArmazenamentoPort armazenamento,
                                ParametrosVideo parametros, Clock clock) {
        this.videosDoDono = videosDoDono;
        this.armazenamento = armazenamento;
        this.parametros = parametros;
        this.clock = clock;
    }

    public UrlAssinada executar(String id) {
        Video video = videosDoDono.obter(id);
        String chave = video.autorizarDownload(clock.instant(), parametros);
        UrlAssinada url = armazenamento.emitirDownload(chave, video.getId());
        // A URL dá acesso ao arquivo: no log vai só a chave (TM-04)
        try (var ignored = Mdc.abrir(Map.of(Mdc.VIDEO_ID, video.getId()))) {
            log.atInfo().addKeyValue("event", "download_emitido").addKeyValue("chave", chave)
                    .log("URL de download emitida");
        }
        return url;
    }
}
