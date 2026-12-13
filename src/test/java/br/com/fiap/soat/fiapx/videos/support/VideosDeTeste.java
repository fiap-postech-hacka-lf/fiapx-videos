package br.com.fiap.soat.fiapx.videos.support;

import br.com.fiap.soat.fiapx.videos.application.video.port.VideoRepositoryPort;
import br.com.fiap.soat.fiapx.videos.domain.video.ChavesArmazenamento;
import br.com.fiap.soat.fiapx.videos.domain.video.CodigoErro;
import br.com.fiap.soat.fiapx.videos.domain.video.NomeArquivo;
import br.com.fiap.soat.fiapx.videos.domain.video.Origem;
import br.com.fiap.soat.fiapx.videos.domain.video.ResultadoProcessamento;
import br.com.fiap.soat.fiapx.videos.domain.video.ResultadoTransicao;
import br.com.fiap.soat.fiapx.videos.domain.video.TamanhoArquivo;
import br.com.fiap.soat.fiapx.videos.domain.video.Video;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Grava vídeos já num estado, passando pelas transições do domínio. */
public final class VideosDeTeste {

    private final VideoRepositoryPort videos;

    public VideosDeTeste(VideoRepositoryPort videos) {
        this.videos = videos;
    }

    public Video aguardandoUpload(String usuario, Instant quando) {
        Video.Criacao criacao = Video.criar(UUID.randomUUID(), usuario, new NomeArquivo("aula.mp4"),
                new TamanhoArquivo(10), "corr-teste", quando);
        Video video = videos.salvar(criacao.video());
        videos.registrarMudanca(video.getId(), criacao.mudanca());
        return video;
    }

    public Video naFila(String usuario, Instant quando) {
        Video video = aguardandoUpload(usuario, quando);
        return gravar(video, video.confirmarUpload(new TamanhoArquivo(10), origem(quando)));
    }

    public Video processando(String usuario, Instant quando) {
        Video video = naFila(usuario, quando);
        return gravar(video, video.iniciarProcessamento(video.getTentativa(), origem(quando)));
    }

    public Video concluido(String usuario, Instant quando) {
        Video video = processando(usuario, quando);
        ResultadoProcessamento resultado = new ResultadoProcessamento(
                ChavesArmazenamento.zip(usuario, video.getId()), 300, new BigDecimal("299.80"), 1234);
        return gravar(video, video.concluir(video.getTentativa(), resultado, origem(quando)));
    }

    public Video falhou(String usuario, CodigoErro codigo, Instant quando) {
        Video video = processando(usuario, quando);
        return gravar(video, video.falhar(video.getTentativa(), codigo, origem(quando)));
    }

    private static Origem origem(Instant quando) {
        return new Origem("corr-teste", null, quando);
    }

    private Video gravar(Video video, ResultadoTransicao resultado) {
        Video salvo = videos.salvar(video);
        videos.registrarMudanca(salvo.getId(), ((ResultadoTransicao.Aplicada) resultado).mudanca());
        return salvo;
    }
}
