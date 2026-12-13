package br.com.fiap.soat.fiapx.videos.domain.video;

import br.com.fiap.soat.fiapx.videos.domain.exception.FormatoNaoSuportadoException;
import br.com.fiap.soat.fiapx.videos.domain.exception.TamanhoExcedidoException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ObjetosDeValorTest {

    private static final UUID VIDEO = UUID.fromString("3f1c9a2e-8b7d-4c6e-9f10-2a3b4c5d6e7f");

    @Test
    void tamanhoVaiDeUmByteA500Mb() {
        assertThat(new TamanhoArquivo(1).bytes()).isEqualTo(1);
        assertThat(new TamanhoArquivo(524_288_000).bytes()).isEqualTo(524_288_000);
        assertThatThrownBy(() -> new TamanhoArquivo(0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TamanhoArquivo(524_288_001)).isInstanceOf(TamanhoExcedidoException.class);
    }

    @Test
    void nomeAceita255CaracteresERecusa256() {
        String nome = "a".repeat(251) + ".mp4";

        assertThat(new NomeArquivo(nome).valor()).hasSize(255);
        assertThatThrownBy(() -> new NomeArquivo("a" + nome)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "   ")
    void nomeVazioEhRecusado(String nome) {
        assertThatThrownBy(() -> new NomeArquivo(nome)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @CsvSource({
            "aula.mp4,MP4,video/mp4",
            "AULA.MOV,MOV,video/quicktime",
            "a.Avi,AVI,video/x-msvideo",
            "a.mkv,MKV,video/x-matroska",
            "a.webm,WEBM,video/webm",
            "video.tar.mp4,MP4,video/mp4"})
    void formatoEContentTypeSaemDaUltimaExtensao(String nome, FormatoVideo formato, String contentType) {
        assertThat(new NomeArquivo(nome).formato()).isEqualTo(formato);
        assertThat(formato.contentType()).isEqualTo(contentType);
    }

    @ParameterizedTest
    @ValueSource(strings = {"video.wmv", "video", "video.", "mp4", "video.mp4.exe"})
    void outrasExtensoesSaoRecusadas(String nome) {
        assertThatThrownBy(() -> new NomeArquivo(nome).formato())
                .isInstanceOf(FormatoNaoSuportadoException.class)
                .hasMessageContaining("mp4, mov, avi, mkv, webm");
    }

    @Test
    void chavesSaoMontadasEAnalisadas() {
        String chave = ChavesArmazenamento.video(Videos.USUARIO, VIDEO, FormatoVideo.MKV);

        assertThat(chave).isEqualTo("videos/" + Videos.USUARIO + "/" + VIDEO + "/original.mkv");
        assertThat(ChavesArmazenamento.analisar(chave))
                .contains(new ChavesArmazenamento.ChaveVideo(Videos.USUARIO, VIDEO, FormatoVideo.MKV));
        assertThat(ChavesArmazenamento.zip(Videos.USUARIO, VIDEO))
                .isEqualTo("zips/" + Videos.USUARIO + "/" + VIDEO + "/frames.zip");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            "videos/../3f1c9a2e-8b7d-4c6e-9f10-2a3b4c5d6e7f/original.mp4",
            "videos/u/extra/3f1c9a2e-8b7d-4c6e-9f10-2a3b4c5d6e7f/original.mp4",
            "videos/u//3f1c9a2e-8b7d-4c6e-9f10-2a3b4c5d6e7f/original.mp4",
            "videos/u/nao-e-uuid/original.mp4",
            "videos/u/3f1c9a2e-8b7d-4c6e-9f10-2a3b4c5d6e7f/original.wmv",
            "videos/u/3f1c9a2e-8b7d-4c6e-9f10-2a3b4c5d6e7f/outro.mp4",
            "zips/u/3f1c9a2e-8b7d-4c6e-9f10-2a3b4c5d6e7f/frames.zip"})
    void chaveForaDoPadraoEhInvalida(String chave) {
        assertThat(ChavesArmazenamento.analisar(chave)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
            "VIDEO_INVALIDO,true", "FORMATO_NAO_SUPORTADO,false", "DURACAO_EXCEDIDA,false", "SEM_FRAMES,true",
            "ARQUIVO_EXPIRADO,false", "TEMPO_ESGOTADO,true", "ERRO_INTERNO,true"})
    void reprocessavelPorCodigoDeErro(CodigoErro codigo, boolean reprocessavel) {
        assertThat(codigo.reprocessavel()).isEqualTo(reprocessavel);
    }

    @Test
    void limiteContaOsTresStatusEmAndamento() {
        List<StatusVideo> emAndamento = Arrays.stream(StatusVideo.values()).filter(StatusVideo::emAndamento).toList();

        assertThat(emAndamento).containsExactly(
                StatusVideo.AGUARDANDO_UPLOAD, StatusVideo.NA_FILA, StatusVideo.PROCESSANDO);
    }

    @ParameterizedTest
    @EnumSource(MotivoMudanca.class)
    void motivoVoltaDoNomeGravado(MotivoMudanca motivo) {
        assertThat(MotivoMudanca.deNome(motivo.nome())).isEqualTo(motivo);
    }

    @Test
    void motivoDesconhecidoEhErro() {
        assertThatThrownBy(() -> MotivoMudanca.deNome("Outro")).isInstanceOf(IllegalArgumentException.class);
    }
}
