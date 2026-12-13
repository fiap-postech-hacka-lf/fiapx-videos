package br.com.fiap.soat.fiapx.videos.adapters.in.web;

import br.com.fiap.soat.fiapx.videos.application.video.ConsultarVideosUseCase.Detalhe;
import br.com.fiap.soat.fiapx.videos.application.video.port.VideoRepositoryPort.Pagina;
import br.com.fiap.soat.fiapx.videos.domain.video.CodigoErro;
import br.com.fiap.soat.fiapx.videos.domain.video.MudancaStatus;
import br.com.fiap.soat.fiapx.videos.domain.video.ParametrosVideo;
import br.com.fiap.soat.fiapx.videos.domain.video.Video;
import org.springframework.stereotype.Component;

import java.time.Clock;

/** Traduz o agregado para os corpos da API, com os campos derivados de retenção e reprocessamento. */
@Component
public class VideoWebMapper {

    private final ParametrosVideo parametros;
    private final Clock clock;

    public VideoWebMapper(ParametrosVideo parametros, Clock clock) {
        this.parametros = parametros;
        this.clock = clock;
    }

    public VideoDtos.PaginaVideos pagina(Pagina encontrados, int pagina, int tamanho) {
        return new VideoDtos.PaginaVideos(encontrados.itens().stream().map(this::resumo).toList(), pagina, tamanho,
                encontrados.total());
    }

    public VideoDtos.VideoResumo resumo(Video v) {
        return new VideoDtos.VideoResumo(v.getId(), v.getNomeArquivo().valor(), v.getTamanho().bytes(),
                v.getStatus().name(), nome(v.getCodigoErro()), v.getTentativa(), v.getCriadoEm(),
                v.getAtualizadoEm(), v.getQtdFrames(), v.expiraEm(parametros).orElse(null));
    }

    public VideoDtos.VideoDetalhe detalhe(Detalhe detalhe) {
        Video v = detalhe.video();
        return new VideoDtos.VideoDetalhe(v.getId(), v.getNomeArquivo().valor(), v.getTamanho().bytes(),
                v.getStatus().name(), nome(v.getCodigoErro()), v.getTentativa(), v.getCriadoEm(),
                v.getAtualizadoEm(), v.getQtdFrames(), v.expiraEm(parametros).orElse(null),
                v.getFormato().extensao(), v.reprocessavel(clock.instant(), parametros), v.getDuracaoSegundos(),
                v.getTamanhoZipBytes(), v.getConcluidoEm(),
                detalhe.historico().stream().map(VideoWebMapper::mudanca).toList());
    }

    private static VideoDtos.Mudanca mudanca(MudancaStatus m) {
        return new VideoDtos.Mudanca(m.de() == null ? null : m.de().name(), m.para().name(), m.motivo().nome(),
                nome(m.codigoErro()), m.tentativa(), m.ocorridoEm());
    }

    private static String nome(CodigoErro codigo) {
        return codigo == null ? null : codigo.name();
    }
}
