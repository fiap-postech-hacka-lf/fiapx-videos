package br.com.fiap.soat.fiapx.videos.adapters.out.persistence.video;

import br.com.fiap.soat.fiapx.videos.application.video.port.VideoRepositoryPort;
import br.com.fiap.soat.fiapx.videos.domain.video.CodigoErro;
import br.com.fiap.soat.fiapx.videos.domain.video.MudancaStatus;
import br.com.fiap.soat.fiapx.videos.domain.video.StatusVideo;
import br.com.fiap.soat.fiapx.videos.domain.video.Video;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Component
public class VideoRepositoryAdapter implements VideoRepositoryPort {

    private static final List<StatusVideo> EM_ANDAMENTO =
            Arrays.stream(StatusVideo.values()).filter(StatusVideo::emAndamento).toList();

    /** Desempate pelo id: a paginação é estável mesmo com vídeos criados no mesmo instante. */
    private static final Sort MAIS_RECENTES = Sort.by(Sort.Order.desc("criadoEm"), Sort.Order.desc("id"));

    /**
     * SKIP LOCKED: duas réplicas reconciliando ao mesmo tempo pegam lotes diferentes. A versão sobe para quem
     * tinha lido o vídeo antes (um consumidor) perder no lock otimista e reaplicar a regra.
     */
    private static final String SQL_EXPIRAR = """
            UPDATE videos
               SET status = ?, codigo_erro = ?, atualizado_em = ?, version = version + 1
             WHERE id IN (SELECT id FROM videos
                           WHERE status = ? AND atualizado_em < ?
                           ORDER BY atualizado_em
                           LIMIT ?
                             FOR UPDATE SKIP LOCKED)
            RETURNING id
            """;

    private final VideoJpaRepository videos;
    private final HistoricoStatusJpaRepository historicos;
    private final JdbcTemplate jdbc;

    public VideoRepositoryAdapter(VideoJpaRepository videos, HistoricoStatusJpaRepository historicos,
                                  JdbcTemplate jdbc) {
        this.videos = videos;
        this.historicos = historicos;
        this.jdbc = jdbc;
    }

    @Override
    @Transactional
    public Video salvar(Video video) {
        return VideoPersistenceMapper.paraDominio(
                videos.saveAndFlush(VideoPersistenceMapper.paraEntidade(video)));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Video> buscarPorId(UUID id) {
        return videos.findById(id).map(VideoPersistenceMapper::paraDominio);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Video> buscarDoDono(UUID id, String usuarioId) {
        return videos.findByIdAndUsuarioId(id, usuarioId).map(VideoPersistenceMapper::paraDominio);
    }

    @Override
    @Transactional(readOnly = true)
    public Pagina listarDoDono(String usuarioId, int pagina, int tamanho) {
        // O JPA só desloca até Integer.MAX_VALUE: uma página além disso está vazia, e não é erro
        if ((long) pagina * tamanho > Integer.MAX_VALUE) {
            return new Pagina(List.of(), videos.countByUsuarioId(usuarioId));
        }
        Page<VideoEntity> encontrados =
                videos.findByUsuarioId(usuarioId, PageRequest.of(pagina, tamanho, MAIS_RECENTES));
        return new Pagina(encontrados.map(VideoPersistenceMapper::paraDominio).getContent(),
                encontrados.getTotalElements());
    }

    @Override
    @Transactional(readOnly = true)
    public int contarEmAndamento(String usuarioId) {
        return videos.countByUsuarioIdAndStatusIn(usuarioId, EM_ANDAMENTO);
    }

    /** Lock consultivo do PostgreSQL, solto no commit ou no rollback. */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void travarUsuario(String usuarioId) {
        jdbc.query("SELECT pg_advisory_xact_lock(hashtext(?))", rs -> {
        }, usuarioId);
    }

    @Override
    @Transactional
    public void registrarMudanca(UUID videoId, MudancaStatus mudanca) {
        historicos.save(VideoPersistenceMapper.paraEntidade(videoId, mudanca));
    }

    @Override
    @Transactional(readOnly = true)
    public List<MudancaStatus> historico(UUID videoId) {
        return historicos.findByVideoIdOrderById(videoId).stream().map(VideoPersistenceMapper::paraDominio).toList();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public List<UUID> expirarPorPrazo(StatusVideo de, Instant paradoDesde, Instant agora, int lote) {
        if (!de.emAndamento()) {
            throw new IllegalArgumentException("Status sem prazo: " + de);
        }
        boolean uploadNaoChegou = de == StatusVideo.AGUARDANDO_UPLOAD;
        StatusVideo para = uploadNaoChegou ? StatusVideo.EXPIRADO : StatusVideo.FALHOU;
        String codigoErro = uploadNaoChegou ? null : CodigoErro.TEMPO_ESGOTADO.name();
        return jdbc.queryForList(SQL_EXPIRAR, UUID.class, para.name(), codigoErro, Timestamp.from(agora), de.name(),
                Timestamp.from(paradoDesde), lote);
    }
}
