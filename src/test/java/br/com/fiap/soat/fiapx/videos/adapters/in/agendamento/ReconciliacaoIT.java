package br.com.fiap.soat.fiapx.videos.adapters.in.agendamento;

import br.com.fiap.soat.fiapx.videos.application.mensageria.LimpezaMensageriaPort;
import br.com.fiap.soat.fiapx.videos.application.video.EventosVideo;
import br.com.fiap.soat.fiapx.videos.application.video.MetricasVideo;
import br.com.fiap.soat.fiapx.videos.application.video.ReconciliarVideosUseCase;
import br.com.fiap.soat.fiapx.videos.application.video.port.VideoRepositoryPort;
import br.com.fiap.soat.fiapx.videos.contratos.ContratoSchemaTest;
import br.com.fiap.soat.fiapx.videos.domain.video.CodigoErro;
import br.com.fiap.soat.fiapx.videos.domain.video.MotivoMudanca;
import br.com.fiap.soat.fiapx.videos.domain.video.MudancaStatus;
import br.com.fiap.soat.fiapx.videos.domain.video.ParametrosVideo;
import br.com.fiap.soat.fiapx.videos.domain.video.StatusVideo;
import br.com.fiap.soat.fiapx.videos.domain.video.Video;
import br.com.fiap.soat.fiapx.videos.support.IntegracaoTest;
import br.com.fiap.soat.fiapx.videos.support.VideosDeTeste;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Prazos (T6, T7 e T8) e limpeza. Os vídeos e o relógio ficam no ano 2000: assim a reconciliação não alcança os
 * vídeos dos outros testes, que dividem o banco.
 */
class ReconciliacaoIT extends IntegracaoTest {

    private static final Instant BASE = Instant.parse("2000-01-01T00:00:00Z");

    @Autowired
    private VideoRepositoryPort repositorio;
    @Autowired
    private EventosVideo eventos;
    @Autowired
    private MetricasVideo metricas;
    @Autowired
    private ParametrosVideo parametros;
    @Autowired
    private TransactionTemplate transacao;
    @Autowired
    private LimpezaMensageriaPort limpeza;
    @Autowired
    private JdbcTemplate jdbc;

    private final String usuario = UUID.randomUUID().toString();
    private VideosDeTeste videos;

    @BeforeEach
    void preparar() {
        videos = new VideosDeTeste(repositorio);
        // O que sobrou de outra execução desta classe também está no ano 2000
        reconciliarEm(BASE.plus(Duration.ofDays(1)), 100);
    }

    @Test
    void cadaStatusVenceNoSeuPrazo() {
        Video upload = videos.aguardandoUpload(usuario, BASE);
        Video fila = videos.naFila(usuario, BASE);
        Video processando = videos.processando(usuario, BASE);

        assertThat(reconciliarEm(BASE.plus(Duration.ofHours(1)).minusSeconds(1), 100)).isZero();
        assertThat(reconciliarEm(BASE.plus(Duration.ofHours(1)).plusSeconds(1), 100)).isEqualTo(2);

        assertThat(atual(upload).getStatus()).isEqualTo(StatusVideo.EXPIRADO);
        assertThat(atual(upload).getCodigoErro()).isNull();
        assertThat(atual(fila).getStatus()).isEqualTo(StatusVideo.NA_FILA);
        assertThat(atual(processando).getStatus()).isEqualTo(StatusVideo.FALHOU);
        assertThat(atual(processando).getCodigoErro()).isEqualTo(CodigoErro.TEMPO_ESGOTADO);
        assertThat(falhas(upload)).isEmpty();

        assertThat(reconciliarEm(BASE.plus(Duration.ofHours(2)).plusSeconds(1), 100)).isEqualTo(1);

        assertThat(atual(fila).getCodigoErro()).isEqualTo(CodigoErro.TEMPO_ESGOTADO);
        assertThat(ultimaMudanca(upload).motivo()).isEqualTo(MotivoMudanca.UPLOAD_EXPIRADO);
        assertThat(ultimaMudanca(fila).motivo()).isEqualTo(MotivoMudanca.PROCESSAMENTO_EXPIRADO);
        assertThat(ultimaMudanca(fila).de()).isEqualTo(StatusVideo.NA_FILA);
        assertThat(falhas(fila)).singleElement().satisfies(evento -> {
            assertThat(ContratoSchemaTest.validar("VideoFalhou.v1", evento)).isEmpty();
            assertThat(evento).contains("TEMPO_ESGOTADO").doesNotContain("causationId");
        });
    }

    @Test
    void duasReplicasMudamCadaVideoUmaVez() {
        List<Video> vencidos = IntStream.range(0, 150).mapToObj(i -> videos.processando(usuario, BASE)).toList();
        Instant agora = BASE.plus(Duration.ofHours(2));

        List<CompletableFuture<Integer>> replicas = IntStream.range(0, 2)
                .mapToObj(i -> CompletableFuture.supplyAsync(() -> reconciliarEm(agora, 10)))
                .toList();
        assertThat(replicas.stream().mapToInt(CompletableFuture::join).sum()).isEqualTo(150);

        assertThat(jdbc.queryForObject("select count(*) from historico_status_video h join videos v on v.id = "
                        + "h.video_id where v.usuario_id = ? and h.motivo = 'ProcessamentoExpirado'",
                Integer.class, usuario)).isEqualTo(150);
        assertThat(jdbc.queryForObject("select count(*) from outbox where envelope->>'type' = 'VideoFalhou' "
                + "and envelope->'payload'->>'usuarioId' = ?", Integer.class, usuario)).isEqualTo(150);
        assertThat(vencidos).allSatisfy(v -> assertThat(atual(v).getStatus()).isEqualTo(StatusVideo.FALHOU));
    }

    @Test
    void limpezaApagaSoOPublicadoEOProcessadoAntigos() {
        Instant corte = BASE.plus(Duration.ofDays(14));
        UUID antiga = outbox(corte.minusSeconds(1));
        UUID recente = outbox(corte.plusSeconds(1));
        UUID pendente = outbox(null);
        UUID processadaAntiga = processada(corte.minusSeconds(1));
        UUID processadaRecente = processada(corte.plusSeconds(1));

        new LimpezaMensageriaJob(limpeza, Duration.ofDays(14),
                Clock.fixed(corte.plus(Duration.ofDays(14)), ZoneOffset.UTC)).executar();

        assertThat(jdbc.queryForList("select id from outbox where id in (?, ?, ?)", UUID.class,
                antiga, recente, pendente)).containsExactlyInAnyOrder(recente, pendente);
        assertThat(jdbc.queryForList("select message_id from mensagem_processada where message_id in (?, ?)",
                UUID.class, processadaAntiga, processadaRecente)).containsExactly(processadaRecente);
        // A pendente tem um destino de teste: sai para o relay não tentar publicá-la
        jdbc.update("delete from outbox where id in (?, ?)", recente, pendente);
    }

    private int reconciliarEm(Instant agora, int lote) {
        return new ReconciliarVideosUseCase(repositorio, eventos, parametros, metricas, transacao,
                Clock.fixed(agora, ZoneOffset.UTC), lote).executar();
    }

    /** Criada no futuro para o relay, que publica por criado_em, não a pegar antes do fim do teste. */
    private UUID outbox(Instant publicadaEm) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into outbox (id, message_id, destino, tipo, envelope, publicado_em) "
                        + "values (?, ?, 'teste-fila', 'Teste', '{}'::jsonb, ?)",
                id, UUID.randomUUID(), publicadaEm == null ? null : Timestamp.from(publicadaEm));
        return id;
    }

    private UUID processada(Instant quando) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into mensagem_processada (message_id, tipo, processada_em) values (?, 'Teste', ?)",
                id, Timestamp.from(quando));
        return id;
    }

    private Video atual(Video video) {
        return repositorio.buscarPorId(video.getId()).orElseThrow();
    }

    private MudancaStatus ultimaMudanca(Video video) {
        return repositorio.historico(video.getId()).getLast();
    }

    private List<String> falhas(Video video) {
        return jdbc.queryForList("select envelope::text from outbox where envelope->>'type' = 'VideoFalhou' "
                + "and envelope->>'videoId' = ?", String.class, video.getId().toString());
    }
}
