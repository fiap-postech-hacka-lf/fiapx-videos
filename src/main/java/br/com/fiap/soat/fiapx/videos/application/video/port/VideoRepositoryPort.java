package br.com.fiap.soat.fiapx.videos.application.video.port;

import br.com.fiap.soat.fiapx.videos.domain.video.MudancaStatus;
import br.com.fiap.soat.fiapx.videos.domain.video.StatusVideo;
import br.com.fiap.soat.fiapx.videos.domain.video.Video;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Persistência dos vídeos e do histórico (padrões de acesso de modelo-de-dados.md, seção 2.3). */
public interface VideoRepositoryPort {

    /** Uma página da lista do dono e o total dele. */
    record Pagina(List<Video> itens, long total) {
    }

    /**
     * Grava o vídeo novo ou alterado. Falha se outra transação o mudou depois da leitura (lock otimista).
     *
     * @return o vídeo com a nova versão
     */
    Video salvar(Video video);

    /** Consumidores das filas: o evento não traz o dono. A API usa {@link #buscarDoDono}. */
    Optional<Video> buscarPorId(UUID id);

    /** O filtro por dono está na consulta: o vídeo de outro usuário não existe (CA04.2). */
    Optional<Video> buscarDoDono(UUID id, String usuarioId);

    /** Do mais recente para o mais antigo. */
    Pagina listarDoDono(String usuarioId, int pagina, int tamanho);

    int contarEmAndamento(String usuarioId);

    /**
     * Serializa, até o fim da transação atual, as operações que contam o limite do usuário. Exige transação.
     */
    void travarUsuario(String usuarioId);

    void registrarMudanca(UUID videoId, MudancaStatus mudanca);

    /** Da mudança mais antiga para a mais recente. */
    List<MudancaStatus> historico(UUID videoId);

    /**
     * Aplica em lote o prazo de um status em andamento: AGUARDANDO_UPLOAD vira EXPIRADO; NA_FILA e PROCESSANDO
     * viram FALHOU (TEMPO_ESGOTADO). O histórico e o outbox são de quem chama, na mesma transação. Exige transação.
     *
     * @param de          status em andamento
     * @param paradoDesde só os que não mudam desde antes deste instante
     * @param agora       novo {@code atualizadoEm}
     * @return os ids alterados, no máximo {@code lote}
     */
    List<UUID> expirarPorPrazo(StatusVideo de, Instant paradoDesde, Instant agora, int lote);
}
