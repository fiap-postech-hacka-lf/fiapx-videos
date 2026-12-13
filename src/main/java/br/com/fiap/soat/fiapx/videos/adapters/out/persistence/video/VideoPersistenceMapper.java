package br.com.fiap.soat.fiapx.videos.adapters.out.persistence.video;

import br.com.fiap.soat.fiapx.videos.domain.video.FormatoVideo;
import br.com.fiap.soat.fiapx.videos.domain.video.MotivoMudanca;
import br.com.fiap.soat.fiapx.videos.domain.video.MudancaStatus;
import br.com.fiap.soat.fiapx.videos.domain.video.NomeArquivo;
import br.com.fiap.soat.fiapx.videos.domain.video.TamanhoArquivo;
import br.com.fiap.soat.fiapx.videos.domain.video.Video;

import java.util.UUID;

/** Traduz entre o agregado e as linhas do banco. */
final class VideoPersistenceMapper {

    private VideoPersistenceMapper() {
    }

    static VideoEntity paraEntidade(Video video) {
        VideoEntity e = new VideoEntity();
        e.setId(video.getId());
        e.setUsuarioId(video.getUsuarioId());
        e.setNomeArquivo(video.getNomeArquivo().valor());
        e.setFormato(video.getFormato().extensao());
        e.setTamanhoBytes(video.getTamanho().bytes());
        e.setChaveVideo(video.getChaveVideo());
        e.setChaveZip(video.getChaveZip());
        e.setStatus(video.getStatus());
        e.setCodigoErro(video.getCodigoErro());
        e.setTentativa(video.getTentativa());
        e.setQtdFrames(video.getQtdFrames());
        e.setDuracaoSegundos(video.getDuracaoSegundos());
        e.setTamanhoZipBytes(video.getTamanhoZipBytes());
        e.setCorrelationId(video.getCorrelationId());
        e.setCriadoEm(video.getCriadoEm());
        e.setAtualizadoEm(video.getAtualizadoEm());
        e.setConcluidoEm(video.getConcluidoEm());
        e.setVersion(video.getVersao());
        return e;
    }

    static Video paraDominio(VideoEntity e) {
        return Video.restaurar()
                .id(e.getId())
                .usuarioId(e.getUsuarioId())
                .nomeArquivo(new NomeArquivo(e.getNomeArquivo()))
                .formato(FormatoVideo.daExtensao(e.getFormato()))
                .tamanho(new TamanhoArquivo(e.getTamanhoBytes()))
                .chaveVideo(e.getChaveVideo())
                .chaveZip(e.getChaveZip())
                .status(e.getStatus())
                .codigoErro(e.getCodigoErro())
                .tentativa(e.getTentativa())
                .qtdFrames(e.getQtdFrames())
                .duracaoSegundos(e.getDuracaoSegundos())
                .tamanhoZipBytes(e.getTamanhoZipBytes())
                .correlationId(e.getCorrelationId())
                .criadoEm(e.getCriadoEm())
                .atualizadoEm(e.getAtualizadoEm())
                .concluidoEm(e.getConcluidoEm())
                .versao(e.getVersion())
                .build();
    }

    static HistoricoStatusEntity paraEntidade(UUID videoId, MudancaStatus mudanca) {
        HistoricoStatusEntity e = new HistoricoStatusEntity();
        e.setVideoId(videoId);
        e.setDe(mudanca.de());
        e.setPara(mudanca.para());
        e.setMotivo(mudanca.motivo().nome());
        e.setCodigoErro(mudanca.codigoErro());
        e.setTentativa(mudanca.tentativa());
        e.setCorrelationId(mudanca.correlationId());
        e.setMessageId(mudanca.messageId());
        e.setOcorridoEm(mudanca.ocorridoEm());
        return e;
    }

    static MudancaStatus paraDominio(HistoricoStatusEntity e) {
        return new MudancaStatus(e.getDe(), e.getPara(), MotivoMudanca.deNome(e.getMotivo()), e.getCodigoErro(),
                e.getTentativa(), e.getCorrelationId(), e.getMessageId(), e.getOcorridoEm());
    }
}
