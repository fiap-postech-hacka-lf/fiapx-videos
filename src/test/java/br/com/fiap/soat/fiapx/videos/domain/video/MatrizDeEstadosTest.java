package br.com.fiap.soat.fiapx.videos.domain.video;

import br.com.fiap.soat.fiapx.videos.domain.exception.ArquivoExpiradoException;
import br.com.fiap.soat.fiapx.videos.domain.exception.EstadoInvalidoException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;

import static br.com.fiap.soat.fiapx.videos.domain.video.MotivoIgnorado.ESTADO_FINAL;
import static br.com.fiap.soat.fiapx.videos.domain.video.MotivoIgnorado.FORA_DE_ORDEM;
import static br.com.fiap.soat.fiapx.videos.domain.video.MotivoIgnorado.RESULTADO_TARDIO;
import static br.com.fiap.soat.fiapx.videos.domain.video.MotivoIgnorado.TENTATIVA_ANTIGA;
import static br.com.fiap.soat.fiapx.videos.domain.video.StatusVideo.AGUARDANDO_UPLOAD;
import static br.com.fiap.soat.fiapx.videos.domain.video.StatusVideo.CONCLUIDO;
import static br.com.fiap.soat.fiapx.videos.domain.video.StatusVideo.EXPIRADO;
import static br.com.fiap.soat.fiapx.videos.domain.video.StatusVideo.FALHOU;
import static br.com.fiap.soat.fiapx.videos.domain.video.StatusVideo.NA_FILA;
import static br.com.fiap.soat.fiapx.videos.domain.video.StatusVideo.PROCESSANDO;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Uma linha por célula da matriz da seção 4 de estados-do-video.md. A linha "(não existe)" só tem a criação
 * no domínio: o 404 e o "ignora" de um vídeo que não existe são da aplicação.
 */
class MatrizDeEstadosTest {

    /** Depois de todos os prazos (1 h e 2 h) e dentro da retenção (7 dias). */
    private static final Instant AGORA = Videos.CRIADO_EM.plus(Duration.ofHours(3));

    enum Gatilho {
        UPLOAD_CONCLUIDO(v -> v.confirmarUpload(new TamanhoArquivo(10), Videos.origem(AGORA))),
        INICIADO(v -> v.iniciarProcessamento(v.getTentativa(), Videos.origem(AGORA))),
        CONCLUIDO_EV(v -> v.concluir(v.getTentativa(), Videos.resultado(v), Videos.origem(AGORA))),
        FALHOU_EV(v -> v.falhar(v.getTentativa(), CodigoErro.VIDEO_INVALIDO, Videos.origem(AGORA))),
        RELOGIO(v -> v.expirarPrazo(Videos.origem(AGORA), Videos.PARAMETROS)),
        REPROCESSAR(v -> v.reprocessar(0, Videos.origem(AGORA), Videos.PARAMETROS));

        private final Function<Video, ResultadoTransicao> acao;

        Gatilho(Function<Video, ResultadoTransicao> acao) {
            this.acao = acao;
        }
    }

    /** O que se espera de uma célula. */
    sealed interface Esperado {
    }

    record Vai(StatusVideo para, MotivoMudanca motivo, EventoAPublicar evento) implements Esperado {
    }

    record Ignora(MotivoIgnorado motivo) implements Esperado {
    }

    record Recusa(Class<? extends RuntimeException> excecao) implements Esperado {
    }

    private static final Recusa CONFLITO = new Recusa(EstadoInvalidoException.class);

    static Stream<Arguments> matriz() {
        var pronto = EventoAPublicar.VIDEO_PRONTO_PARA_PROCESSAR;
        var falhou = EventoAPublicar.VIDEO_FALHOU;
        var concluido = new Vai(CONCLUIDO, MotivoMudanca.PROCESSAMENTO_CONCLUIDO, null);
        var falha = new Vai(FALHOU, MotivoMudanca.PROCESSAMENTO_FALHOU, falhou);
        var prazo = new Vai(FALHOU, MotivoMudanca.PROCESSAMENTO_EXPIRADO, falhou);
        var fora = new Ignora(FORA_DE_ORDEM);
        var fim = new Ignora(ESTADO_FINAL);
        return Stream.of(
                linha(AGUARDANDO_UPLOAD,
                        new Vai(NA_FILA, MotivoMudanca.UPLOAD_CONCLUIDO, pronto), fora, fora, fora,
                        new Vai(EXPIRADO, MotivoMudanca.UPLOAD_EXPIRADO, null), CONFLITO),
                linha(NA_FILA,
                        fora, new Vai(PROCESSANDO, MotivoMudanca.PROCESSAMENTO_INICIADO, null), concluido, falha,
                        prazo, CONFLITO),
                linha(PROCESSANDO, fora, fora, concluido, falha, prazo, CONFLITO),
                linha(CONCLUIDO, fim, fim, fim, fim, fim, CONFLITO),
                linha(FALHOU,
                        fim, fim, new Ignora(RESULTADO_TARDIO), fim, fim,
                        new Vai(NA_FILA, MotivoMudanca.REPROCESSAMENTO_SOLICITADO, pronto)),
                linha(EXPIRADO, fim, fim, fim, fim, fim, CONFLITO)
        ).flatMap(Function.identity());
    }

    private static Stream<Arguments> linha(StatusVideo de, Esperado... esperados) {
        Gatilho[] gatilhos = Gatilho.values();
        assertThat(esperados).hasSameSizeAs(gatilhos);
        return Stream.of(gatilhos).map(g -> Arguments.of(de, g, esperados[g.ordinal()]));
    }

    @ParameterizedTest(name = "{0} + {1} -> {2}")
    @MethodSource("matriz")
    void celulaDaMatriz(StatusVideo de, Gatilho gatilho, Esperado esperado) {
        Video video = Videos.em(de).build();

        if (esperado instanceof Recusa recusa) {
            assertThatThrownBy(() -> gatilho.acao.apply(video)).isInstanceOf(recusa.excecao());
            assertThat(video.getStatus()).isEqualTo(de);
        } else if (esperado instanceof Ignora ignora) {
            assertThat(gatilho.acao.apply(video)).isEqualTo(new ResultadoTransicao.Ignorada(ignora.motivo()));
            assertThat(video.getStatus()).isEqualTo(de);
            assertThat(video.getAtualizadoEm()).isEqualTo(Videos.CRIADO_EM);
        } else if (esperado instanceof Vai vai) {
            var aplicada = (ResultadoTransicao.Aplicada) gatilho.acao.apply(video);
            assertThat(video.getStatus()).isEqualTo(vai.para());
            assertThat(video.getAtualizadoEm()).isEqualTo(AGORA);
            assertThat(aplicada.evento()).isEqualTo(Optional.ofNullable(vai.evento()));
            assertThat(aplicada.mudanca().de()).isEqualTo(de);
            assertThat(aplicada.mudanca().para()).isEqualTo(vai.para());
            assertThat(aplicada.mudanca().motivo()).isEqualTo(vai.motivo());
            assertThat(aplicada.mudanca().codigoErro()).isEqualTo(video.getCodigoErro());
            assertThat(aplicada.mudanca().tentativa()).isEqualTo(video.getTentativa());
            assertThat(aplicada.mudanca().ocorridoEm()).isEqualTo(AGORA);
        }
    }

    /** Coluna GET /download. */
    @ParameterizedTest
    @EnumSource(StatusVideo.class)
    void download(StatusVideo status) {
        Video video = Videos.em(status).build();
        if (status == CONCLUIDO) {
            assertThat(video.autorizarDownload(AGORA, Videos.PARAMETROS)).isEqualTo(video.getChaveZip());
        } else {
            assertThatThrownBy(() -> video.autorizarDownload(AGORA, Videos.PARAMETROS))
                    .isInstanceOf(EstadoInvalidoException.class);
        }
    }

    @Test
    void downloadValeAteOExpiraEmEDepoisResponde410() {
        Video video = Videos.em(CONCLUIDO).build();
        Instant expiraEm = video.expiraEm(Videos.PARAMETROS).orElseThrow();

        assertThat(expiraEm).isEqualTo(Videos.CRIADO_EM.plus(Duration.ofDays(7)));
        assertThat(video.autorizarDownload(expiraEm, Videos.PARAMETROS)).isNotNull();
        assertThatThrownBy(() -> video.autorizarDownload(expiraEm.plusSeconds(1), Videos.PARAMETROS))
                .isInstanceOf(ArquivoExpiradoException.class);
        assertThat(video.getStatus()).isEqualTo(CONCLUIDO);
    }

    /** Coluna POST /api/videos: cada pedido cria outro vídeo, em qualquer estado (HS-06). */
    @Test
    void criarSempreNasceEmAguardandoUploadComOHistorico() {
        UUID id = UUID.randomUUID();
        Video.Criacao criacao = Video.criar(id, Videos.USUARIO, new NomeArquivo("Aula.MP4"),
                new TamanhoArquivo(5), "corr-1", AGORA);

        Video video = criacao.video();
        assertThat(video.getStatus()).isEqualTo(AGUARDANDO_UPLOAD);
        assertThat(video.getTentativa()).isEqualTo(1);
        assertThat(video.getFormato()).isEqualTo(FormatoVideo.MP4);
        assertThat(video.getChaveVideo()).isEqualTo("videos/" + Videos.USUARIO + "/" + id + "/original.mp4");
        assertThat(video.getCriadoEm()).isEqualTo(AGORA);
        assertThat(video.getAtualizadoEm()).isEqualTo(AGORA);
        assertThat(video.getVersao()).isNull();
        assertThat(criacao.mudanca()).isEqualTo(new MudancaStatus(null, AGUARDANDO_UPLOAD,
                MotivoMudanca.UPLOAD_SOLICITADO, null, 1, "corr-1", null, AGORA));
    }

    static Stream<Arguments> eventosDeOutraTentativa() {
        return Stream.of(StatusVideo.values()).flatMap(status -> Stream.of(
                Arguments.of(status, (Function<Video, ResultadoTransicao>)
                        v -> v.iniciarProcessamento(1, Videos.origem(AGORA))),
                Arguments.of(status, (Function<Video, ResultadoTransicao>)
                        v -> v.concluir(1, Videos.resultado(v), Videos.origem(AGORA))),
                Arguments.of(status, (Function<Video, ResultadoTransicao>)
                        v -> v.falhar(1, CodigoErro.ERRO_INTERNO, Videos.origem(AGORA)))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("eventosDeOutraTentativa")
    void eventoDeOutraTentativaEhIgnoradoEmQualquerEstado(StatusVideo status,
                                                          Function<Video, ResultadoTransicao> evento) {
        Video video = Videos.em(status).tentativa(2).build();

        assertThat(evento.apply(video)).isEqualTo(new ResultadoTransicao.Ignorada(TENTATIVA_ANTIGA));
        assertThat(video.getStatus()).isEqualTo(status);
    }
}
