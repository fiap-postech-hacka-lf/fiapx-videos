package br.com.fiap.soat.fiapx.videos.adapters.out.persistence.video;

import br.com.fiap.soat.fiapx.videos.application.video.port.VideoRepositoryPort;
import br.com.fiap.soat.fiapx.videos.domain.video.ChavesArmazenamento;
import br.com.fiap.soat.fiapx.videos.domain.video.CodigoErro;
import br.com.fiap.soat.fiapx.videos.domain.video.MudancaStatus;
import br.com.fiap.soat.fiapx.videos.domain.video.NomeArquivo;
import br.com.fiap.soat.fiapx.videos.domain.video.Origem;
import br.com.fiap.soat.fiapx.videos.domain.video.ResultadoProcessamento;
import br.com.fiap.soat.fiapx.videos.domain.video.ResultadoTransicao;
import br.com.fiap.soat.fiapx.videos.domain.video.StatusVideo;
import br.com.fiap.soat.fiapx.videos.domain.video.TamanhoArquivo;
import br.com.fiap.soat.fiapx.videos.domain.video.Video;
import br.com.fiap.soat.fiapx.videos.support.IntegracaoTest;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Cada teste usa o próprio usuário: a base é compartilhada entre os ITs. */
@Slf4j
class VideoRepositoryAdapterIT extends IntegracaoTest {

    /** Microssegundos: a precisão do TIMESTAMPTZ. */
    private static final Instant AGORA = Instant.now().truncatedTo(ChronoUnit.MICROS);

    @Autowired
    private VideoRepositoryPort repositorio;

    @Autowired
    private TransactionTemplate transacao;

    @Autowired
    private JdbcTemplate jdbc;

    private final String usuario = UUID.randomUUID().toString();

    @Test
    void gravaELeTodosOsCampos() {
        Video novo = criar(usuario, AGORA);
        Video video = repositorio.salvar(novo);
        assertThat(video.getVersao()).isZero();

        video.confirmarUpload(new TamanhoArquivo(99), origem(AGORA));
        video = repositorio.salvar(video);
        video.concluir(1, new ResultadoProcessamento(ChavesArmazenamento.zip(usuario, video.getId()), 3, new BigDecimal("1.50"), 7), origem(AGORA));
        video = repositorio.salvar(video);

        assertThat(video.getVersao()).isEqualTo(2);
        assertThat(repositorio.buscarPorId(video.getId())).get()
                .usingRecursiveComparison().isEqualTo(video);
        assertThat(video.getDuracaoSegundos()).isEqualByComparingTo("1.5");
    }

    @Test
    void videoDeOutroUsuarioNaoExiste() {
        Video video = repositorio.salvar(criar(usuario, AGORA));

        assertThat(repositorio.buscarDoDono(video.getId(), usuario)).isPresent();
        assertThat(repositorio.buscarDoDono(video.getId(), "outro")).isEmpty();
    }

    @Test
    void listaDoMaisRecenteParaOMaisAntigoComDesempatePeloIdETotal() {
        Video antigo = repositorio.salvar(criar(usuario, AGORA.minusSeconds(60)));
        Video a = repositorio.salvar(criar(usuario, AGORA));
        Video b = repositorio.salvar(criar(usuario, AGORA));
        repositorio.salvar(criar("outro-" + usuario, AGORA));
        // A ordem do UUID no Postgres é a do texto, e não a de UUID.compareTo
        List<UUID> empatados = a.getId().toString().compareTo(b.getId().toString()) > 0
                ? List.of(a.getId(), b.getId()) : List.of(b.getId(), a.getId());

        var primeira = repositorio.listarDoDono(usuario, 0, 2);
        var segunda = repositorio.listarDoDono(usuario, 1, 2);

        assertThat(primeira.total()).isEqualTo(3);
        assertThat(primeira.itens()).extracting(Video::getId).containsExactlyElementsOf(empatados);
        assertThat(segunda.itens()).extracting(Video::getId).containsExactly(antigo.getId());
    }

    @Test
    void historicoVoltaNaOrdemEmQueFoiGravado() {
        Video.Criacao criacao = Video.criar(UUID.randomUUID(), usuario, new NomeArquivo("a.mp4"),
                new TamanhoArquivo(10), "c1", AGORA);
        Video video = repositorio.salvar(criacao.video());
        repositorio.registrarMudanca(video.getId(), criacao.mudanca());
        var aplicada = (ResultadoTransicao.Aplicada) video.confirmarUpload(new TamanhoArquivo(10), origem(AGORA));
        repositorio.registrarMudanca(video.getId(), aplicada.mudanca());

        assertThat(repositorio.historico(video.getId()))
                .containsExactly(criacao.mudanca(), aplicada.mudanca());
    }

    @Test
    void lockOtimistaRecusaQuemLeuAntesDaOutraAlteracao() {
        Video salvo = repositorio.salvar(criar(usuario, AGORA));
        Video primeiro = repositorio.buscarPorId(salvo.getId()).orElseThrow();
        Video segundo = repositorio.buscarPorId(salvo.getId()).orElseThrow();
        primeiro.confirmarUpload(new TamanhoArquivo(10), origem(AGORA));
        segundo.confirmarUpload(new TamanhoArquivo(10), origem(AGORA));
        repositorio.salvar(primeiro);

        assertThatThrownBy(() -> repositorio.salvar(segundo))
                .isInstanceOf(OptimisticLockingFailureException.class);
    }

    @Test
    void travarUsuarioFazASegundaTransacaoEsperarAPrimeira() throws Exception {
        CountDownLatch travou = new CountDownLatch(1);
        CountDownLatch podeConfirmar = new CountDownLatch(1);
        CompletableFuture<Void> primeira = CompletableFuture.runAsync(() -> transacao.executeWithoutResult(s -> {
            repositorio.travarUsuario(usuario);
            repositorio.salvar(criar(usuario, AGORA));
            travou.countDown();
            aguardar(podeConfirmar);
        }));
        assertThat(travou.await(10, TimeUnit.SECONDS)).isTrue();
        CompletableFuture<Integer> segunda = CompletableFuture.supplyAsync(() -> transacao.execute(s -> {
            repositorio.travarUsuario(usuario);
            return repositorio.contarEmAndamento(usuario);
        }));

        assertThatThrownBy(() -> segunda.get(500, TimeUnit.MILLISECONDS))
                .isInstanceOf(java.util.concurrent.TimeoutException.class);
        podeConfirmar.countDown();

        primeira.get(10, TimeUnit.SECONDS);
        assertThat(segunda.get(10, TimeUnit.SECONDS)).isEqualTo(1);
    }

    @Test
    void travarEExpirarExigemTransacao() {
        assertThatThrownBy(() -> repositorio.travarUsuario(usuario))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> repositorio.expirarPorPrazo(StatusVideo.NA_FILA, AGORA, AGORA, 1))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void expirarPorPrazoMudaSoOsParadosEmLotes() {
        // Datas de 2000: só estas linhas ficam abaixo do corte
        Instant antigo = Instant.parse("2000-01-01T00:00:00Z");
        Instant corte = Instant.parse("2001-01-01T00:00:00Z");
        List<UUID> parados = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            parados.add(repositorio.salvar(criar(usuario, antigo)).getId());
        }
        Video recente = repositorio.salvar(criar(usuario, AGORA));

        List<UUID> primeiroLote = expirar(StatusVideo.AGUARDANDO_UPLOAD, corte, 2);
        List<UUID> segundoLote = expirar(StatusVideo.AGUARDANDO_UPLOAD, corte, 2);

        assertThat(primeiroLote).hasSize(2);
        assertThat(segundoLote).hasSize(1);
        assertThat(expirar(StatusVideo.AGUARDANDO_UPLOAD, corte, 2)).isEmpty();
        List<UUID> todos = new ArrayList<>(primeiroLote);
        todos.addAll(segundoLote);
        assertThat(todos).containsExactlyInAnyOrderElementsOf(parados);
        Video expirado = repositorio.buscarPorId(parados.get(0)).orElseThrow();
        assertThat(expirado.getStatus()).isEqualTo(StatusVideo.EXPIRADO);
        assertThat(expirado.getAtualizadoEm()).isEqualTo(AGORA);
        assertThat(expirado.getVersao()).isEqualTo(1);
        assertThat(repositorio.buscarPorId(recente.getId()).orElseThrow().getStatus())
                .isEqualTo(StatusVideo.AGUARDANDO_UPLOAD);
    }

    @Test
    void prazoDeFilaViraFalhouPorTempoEsgotado() {
        Instant antigo = Instant.parse("1999-01-01T00:00:00Z");
        Video video = criar(usuario, antigo);
        video.confirmarUpload(new TamanhoArquivo(10), origem(antigo));
        UUID id = repositorio.salvar(video).getId();

        assertThat(expirar(StatusVideo.NA_FILA, antigo.plusSeconds(1), 10)).containsExactly(id);

        Video falhou = repositorio.buscarPorId(id).orElseThrow();
        assertThat(falhou.getStatus()).isEqualTo(StatusVideo.FALHOU);
        assertThat(falhou.getCodigoErro()).isEqualTo(CodigoErro.TEMPO_ESGOTADO);
    }

    @Test
    void statusSemPrazoEhRecusado() {
        assertThatThrownBy(() -> expirar(StatusVideo.CONCLUIDO, AGORA, 1))
                .hasMessageContaining("Status sem prazo");
    }

    /** Só registra o plano: com a tabela pequena o Postgres pode preferir outro caminho. */
    @Test
    void planoDaContagemDeEmAndamento() {
        String plano = transacao.execute(s -> {
            jdbc.execute("SET LOCAL enable_seqscan = off");
            return String.join("\n", jdbc.queryForList("EXPLAIN SELECT count(*) FROM videos WHERE usuario_id = 'u' "
                    + "AND status IN ('AGUARDANDO_UPLOAD','NA_FILA','PROCESSANDO')", String.class));
        });

        log.info("Plano da contagem de em andamento:\n{}", plano);
        assertThat(plano).isNotBlank();
    }

    private List<UUID> expirar(StatusVideo de, Instant corte, int lote) {
        return transacao.execute(s -> repositorio.expirarPorPrazo(de, corte, AGORA, lote));
    }

    private static Video criar(String usuarioId, Instant quando) {
        return Video.criar(UUID.randomUUID(), usuarioId, new NomeArquivo("aula.mp4"), new TamanhoArquivo(10),
                "corr", quando).video();
    }

    private static Origem origem(Instant quando) {
        return new Origem("corr", UUID.randomUUID(), quando);
    }

    private static void aguardar(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("latch não liberado");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
