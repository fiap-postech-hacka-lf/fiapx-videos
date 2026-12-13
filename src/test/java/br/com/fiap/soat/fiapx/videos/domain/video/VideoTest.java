package br.com.fiap.soat.fiapx.videos.domain.video;

import br.com.fiap.soat.fiapx.videos.domain.exception.ArquivoExpiradoException;
import br.com.fiap.soat.fiapx.videos.domain.exception.LimiteEmAndamentoException;
import br.com.fiap.soat.fiapx.videos.domain.exception.ReprocessamentoNaoPermitidoException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Efeitos das transições e guardas que não cabem na matriz. */
class VideoTest {

    private static final Instant AGORA = Videos.CRIADO_EM.plus(Duration.ofMinutes(10));
    /** Último instante em que o original ainda dura as 3 h exigidas. */
    private static final Instant LIMITE_REPROCESSAR =
            Videos.CRIADO_EM.plus(Duration.ofDays(7)).minus(Duration.ofHours(3));

    @Test
    void confirmarUploadGravaOTamanhoReal() {
        Video video = Videos.em(StatusVideo.AGUARDANDO_UPLOAD).build();

        video.confirmarUpload(new TamanhoArquivo(1234), Videos.origem(AGORA));

        assertThat(video.getTamanho().bytes()).isEqualTo(1234);
    }

    @Test
    void concluirGravaOResultadoEAHoraDoServico() {
        Video video = Videos.em(StatusVideo.PROCESSANDO).build();

        video.concluir(1, Videos.resultado(video), Videos.origem(AGORA));

        assertThat(video.getChaveZip()).isEqualTo(ChavesArmazenamento.zip(Videos.USUARIO, video.getId()));
        assertThat(video.getQtdFrames()).isEqualTo(300);
        assertThat(video.getDuracaoSegundos()).isEqualByComparingTo("299.8");
        assertThat(video.getTamanhoZipBytes()).isEqualTo(5000);
        assertThat(video.getConcluidoEm()).isEqualTo(AGORA);
    }

    @ParameterizedTest
    @CsvSource({"zips/outro-usuario/%s/frames.zip", "zips/%2$s/outro-video/frames.zip",
            "videos/%2$s/%1$s/original.mp4"})
    void concluirComAChaveDeOutroArquivoNaoMudaOVideo(String modelo) {
        Video video = Videos.em(StatusVideo.PROCESSANDO).build();
        ResultadoProcessamento alheio = new ResultadoProcessamento(
                modelo.formatted(video.getId(), Videos.USUARIO), 300, new BigDecimal("299.80"), 5000L);

        assertThatThrownBy(() -> video.concluir(1, alheio, Videos.origem(AGORA)))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(video.getStatus()).isEqualTo(StatusVideo.PROCESSANDO);
        assertThat(video.getChaveZip()).isNull();
    }

    @Test
    void falharGravaOCodigoDeErro() {
        Video video = Videos.em(StatusVideo.NA_FILA).build();

        video.falhar(1, CodigoErro.SEM_FRAMES, Videos.origem(AGORA));

        assertThat(video.getCodigoErro()).isEqualTo(CodigoErro.SEM_FRAMES);
    }

    @ParameterizedTest
    @CsvSource({"AGUARDANDO_UPLOAD,60", "NA_FILA,120", "PROCESSANDO,60"})
    void prazoSoVenceDepoisDoTempoDoEstado(StatusVideo status, long minutos) {
        Video video = Videos.em(status).build();
        Instant noPrazo = Videos.CRIADO_EM.plus(Duration.ofMinutes(minutos));

        assertThat(video.expirarPrazo(Videos.origem(noPrazo), Videos.PARAMETROS))
                .isEqualTo(new ResultadoTransicao.Ignorada(MotivoIgnorado.PRAZO_NAO_VENCIDO));
        assertThat(video.expirarPrazo(Videos.origem(noPrazo.plusMillis(1)), Videos.PARAMETROS))
                .isInstanceOf(ResultadoTransicao.Aplicada.class);
        assertThat(video.getCodigoErro())
                .isEqualTo(status == StatusVideo.AGUARDANDO_UPLOAD ? null : CodigoErro.TEMPO_ESGOTADO);
    }

    @Test
    void reprocessarAbreNovaTentativaComOCorrelationIdDaRequisicao() {
        Video video = Videos.em(StatusVideo.FALHOU).build();

        video.reprocessar(9, Videos.origem(AGORA), Videos.PARAMETROS);

        assertThat(video.getTentativa()).isEqualTo(2);
        assertThat(video.getCodigoErro()).isNull();
        assertThat(video.getCorrelationId()).isEqualTo("corr-evento");
        assertThat(video.getStatus()).isEqualTo(StatusVideo.NA_FILA);
    }

    @Test
    void outrosGatilhosNaoTrocamOCorrelationIdDaTentativa() {
        Video video = Videos.em(StatusVideo.NA_FILA).build();

        video.iniciarProcessamento(1, Videos.origem(AGORA));

        assertThat(video.getCorrelationId()).isEqualTo("corr-criacao");
    }

    @ParameterizedTest
    @EnumSource(value = CodigoErro.class, names = {"FORMATO_NAO_SUPORTADO", "DURACAO_EXCEDIDA"})
    void violacaoDeRegraNaoReprocessa(CodigoErro codigo) {
        Video video = Videos.em(StatusVideo.FALHOU).codigoErro(codigo).build();

        assertThatThrownBy(() -> video.reprocessar(0, Videos.origem(AGORA), Videos.PARAMETROS))
                .isInstanceOf(ReprocessamentoNaoPermitidoException.class);
        assertThat(video.reprocessavel(AGORA, Videos.PARAMETROS)).isFalse();
    }

    @Test
    void originalApagadoResponde410() {
        Video video = Videos.em(StatusVideo.FALHOU).codigoErro(CodigoErro.ARQUIVO_EXPIRADO).build();

        assertThatThrownBy(() -> video.reprocessar(0, Videos.origem(AGORA), Videos.PARAMETROS))
                .isInstanceOf(ArquivoExpiradoException.class);
    }

    @Test
    void reprocessarExigeTresHorasDeValidadeDoOriginal() {
        Video noLimite = Videos.em(StatusVideo.FALHOU).build();
        Video depois = Videos.em(StatusVideo.FALHOU).build();

        assertThat(noLimite.reprocessavel(LIMITE_REPROCESSAR, Videos.PARAMETROS)).isTrue();
        assertThat(depois.reprocessavel(LIMITE_REPROCESSAR.plusSeconds(1), Videos.PARAMETROS)).isFalse();
        noLimite.reprocessar(0, Videos.origem(LIMITE_REPROCESSAR), Videos.PARAMETROS);
        assertThatThrownBy(() -> depois.reprocessar(0, Videos.origem(LIMITE_REPROCESSAR.plusSeconds(1)),
                Videos.PARAMETROS)).isInstanceOf(ArquivoExpiradoException.class);
    }

    @Test
    void reprocessarRespeitaOLimiteEmAndamento() {
        Video video = Videos.em(StatusVideo.FALHOU).build();

        assertThatThrownBy(() -> video.reprocessar(10, Videos.origem(AGORA), Videos.PARAMETROS))
                .isInstanceOf(LimiteEmAndamentoException.class);
        assertThat(video.getTentativa()).isEqualTo(1);
    }

    @Test
    void soFalhouEhReprocessavelESoConcluidoTemExpiraEm() {
        Video video = Videos.em(StatusVideo.NA_FILA).build();

        assertThat(video.reprocessavel(AGORA, Videos.PARAMETROS)).isFalse();
        assertThat(video.expiraEm(Videos.PARAMETROS)).isEmpty();
        assertThat(video.validadeOriginal(Videos.PARAMETROS))
                .isEqualTo(Videos.CRIADO_EM.plus(Duration.ofDays(7)));
    }
}
