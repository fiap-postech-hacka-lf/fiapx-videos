package br.com.fiap.soat.fiapx.videos.domain.video;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** Fábrica de vídeos em cada estado para os testes. */
public final class Videos {

    public static final Instant CRIADO_EM = Instant.parse("2026-12-05T12:00:00Z");
    public static final String USUARIO = "a4c8e4d8-1071-4f2a-9b1c-2d3e4f5a6b7c";
    public static final ParametrosVideo PARAMETROS = new ParametrosVideo(Duration.ofDays(7), Duration.ofHours(1),
            Duration.ofHours(2), Duration.ofHours(1), 10, Duration.ofHours(3));

    private Videos() {
    }

    public static Video.Restauracao em(StatusVideo status) {
        UUID id = UUID.randomUUID();
        Video.Restauracao video = Video.restaurar()
                .id(id)
                .usuarioId(USUARIO)
                .nomeArquivo(new NomeArquivo("aula.mp4"))
                .formato(FormatoVideo.MP4)
                .tamanho(new TamanhoArquivo(1000))
                .chaveVideo(ChavesArmazenamento.video(USUARIO, id, FormatoVideo.MP4))
                .status(status)
                .tentativa(1)
                .correlationId("corr-criacao")
                .criadoEm(CRIADO_EM)
                .atualizadoEm(CRIADO_EM)
                .versao(0L);
        if (status == StatusVideo.FALHOU) {
            video.codigoErro(CodigoErro.ERRO_INTERNO);
        }
        if (status == StatusVideo.CONCLUIDO) {
            video.chaveZip(ChavesArmazenamento.zip(USUARIO, id)).qtdFrames(10).duracaoSegundos(BigDecimal.TEN)
                    .tamanhoZipBytes(2000L).concluidoEm(CRIADO_EM);
        }
        return video;
    }

    public static Origem origem(Instant quando) {
        return new Origem("corr-evento", UUID.randomUUID(), quando);
    }

    public static ResultadoProcessamento resultado(Video video) {
        return new ResultadoProcessamento(ChavesArmazenamento.zip(video.getUsuarioId(), video.getId()), 300, new BigDecimal("299.80"), 5000L);
    }
}
