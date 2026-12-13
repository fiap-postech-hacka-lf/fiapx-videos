package br.com.fiap.soat.fiapx.videos.domain.video;

import br.com.fiap.soat.fiapx.videos.domain.exception.ArquivoExpiradoException;
import br.com.fiap.soat.fiapx.videos.domain.exception.EstadoInvalidoException;
import br.com.fiap.soat.fiapx.videos.domain.exception.LimiteEmAndamentoException;
import br.com.fiap.soat.fiapx.videos.domain.exception.ReprocessamentoNaoPermitidoException;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Agregado Vídeo: a única porta de mudança de estado (transições T1 a T9 de estados-do-video.md).
 * Não lê relógio: o instante sempre chega por parâmetro.
 */
@Getter
@Builder(builderMethodName = "restaurar", builderClassName = "Restauracao")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class Video {

    private final UUID id;
    private final String usuarioId;
    private final NomeArquivo nomeArquivo;
    private final FormatoVideo formato;
    private TamanhoArquivo tamanho;
    private final String chaveVideo;
    private String chaveZip;
    private StatusVideo status;
    private CodigoErro codigoErro;
    private int tentativa;
    private Integer qtdFrames;
    private BigDecimal duracaoSegundos;
    private Long tamanhoZipBytes;
    /** Da requisição que iniciou a tentativa atual. */
    private String correlationId;
    private final Instant criadoEm;
    /** Última mudança de status: base dos prazos da reconciliação. */
    private Instant atualizadoEm;
    private Instant concluidoEm;
    /** Lock otimista; nulo enquanto o vídeo não foi gravado. */
    private final Long versao;

    /** Vídeo novo e a primeira linha do histórico (T1). */
    public record Criacao(Video video, MudancaStatus mudanca) {
    }

    public static Criacao criar(UUID id, String usuarioId, NomeArquivo nomeArquivo, TamanhoArquivo tamanho,
                                String correlationId, Instant agora) {
        FormatoVideo formato = nomeArquivo.formato();
        Video video = restaurar()
                .id(id)
                .usuarioId(usuarioId)
                .nomeArquivo(nomeArquivo)
                .formato(formato)
                .tamanho(tamanho)
                .chaveVideo(ChavesArmazenamento.video(usuarioId, id, formato))
                .status(StatusVideo.AGUARDANDO_UPLOAD)
                .tentativa(1)
                .correlationId(correlationId)
                .criadoEm(agora)
                .atualizadoEm(agora)
                .build();
        return new Criacao(video, new MudancaStatus(null, StatusVideo.AGUARDANDO_UPLOAD,
                MotivoMudanca.UPLOAD_SOLICITADO, null, 1, correlationId, null, agora));
    }

    /** T2. A conferência de que a chave é deste vídeo e deste usuário é de quem recebe o ObjectCreated. */
    public ResultadoTransicao confirmarUpload(TamanhoArquivo tamanhoReal, Origem origem) {
        if (status != StatusVideo.AGUARDANDO_UPLOAD) {
            return ignorada(status.emAndamento() ? MotivoIgnorado.FORA_DE_ORDEM : MotivoIgnorado.ESTADO_FINAL);
        }
        tamanho = tamanhoReal;
        return mudar(StatusVideo.NA_FILA, MotivoMudanca.UPLOAD_CONCLUIDO, origem,
                EventoAPublicar.VIDEO_PRONTO_PARA_PROCESSAR);
    }

    /** T3. */
    public ResultadoTransicao iniciarProcessamento(int tentativaDoEvento, Origem origem) {
        Optional<MotivoIgnorado> recusa = recusarEvento(tentativaDoEvento);
        if (recusa.isPresent()) {
            return ignorada(recusa.get());
        }
        if (status != StatusVideo.NA_FILA) {
            return ignorada(MotivoIgnorado.FORA_DE_ORDEM);
        }
        return mudar(StatusVideo.PROCESSANDO, MotivoMudanca.PROCESSAMENTO_INICIADO, origem, null);
    }

    /**
     * T4. Aceita NA_FILA porque o ProcessamentoIniciado pode se perder ou atrasar.
     *
     * @throws IllegalArgumentException se a chave do pacote não é a deste vídeo: o download assina a chave
     *                                  gravada, e outra entregaria o arquivo de outra pessoa
     */
    public ResultadoTransicao concluir(int tentativaDoEvento, ResultadoProcessamento resultado, Origem origem) {
        if (tentativaDoEvento == tentativa && status == StatusVideo.FALHOU) {
            return ignorada(MotivoIgnorado.RESULTADO_TARDIO);
        }
        Optional<MotivoIgnorado> recusa = recusarEvento(tentativaDoEvento);
        if (recusa.isPresent()) {
            return ignorada(recusa.get());
        }
        if (!aguardandoResultado()) {
            return ignorada(MotivoIgnorado.FORA_DE_ORDEM);
        }
        if (!ChavesArmazenamento.zip(usuarioId, id).equals(resultado.chaveZip())) {
            throw new IllegalArgumentException("A chaveZip do resultado não é a deste vídeo");
        }
        chaveZip = resultado.chaveZip();
        qtdFrames = resultado.qtdFrames();
        duracaoSegundos = resultado.duracaoSegundos();
        tamanhoZipBytes = resultado.tamanhoZipBytes();
        concluidoEm = origem.ocorridoEm();
        return mudar(StatusVideo.CONCLUIDO, MotivoMudanca.PROCESSAMENTO_CONCLUIDO, origem, null);
    }

    /** T5. */
    public ResultadoTransicao falhar(int tentativaDoEvento, CodigoErro codigo, Origem origem) {
        Optional<MotivoIgnorado> recusa = recusarEvento(tentativaDoEvento);
        if (recusa.isPresent()) {
            return ignorada(recusa.get());
        }
        if (!aguardandoResultado()) {
            return ignorada(MotivoIgnorado.FORA_DE_ORDEM);
        }
        codigoErro = codigo;
        return mudar(StatusVideo.FALHOU, MotivoMudanca.PROCESSAMENTO_FALHOU, origem, EventoAPublicar.VIDEO_FALHOU);
    }

    /** T6, T7 e T8: o prazo do estado atual, contado desde a última mudança de status. */
    public ResultadoTransicao expirarPrazo(Origem origem, ParametrosVideo parametros) {
        if (!status.emAndamento()) {
            return ignorada(MotivoIgnorado.ESTADO_FINAL);
        }
        Duration prazo = switch (status) {
            case AGUARDANDO_UPLOAD -> parametros.prazoUpload();
            case NA_FILA -> parametros.prazoFila();
            default -> parametros.prazoProcessamento();
        };
        if (!atualizadoEm.plus(prazo).isBefore(origem.ocorridoEm())) {
            return ignorada(MotivoIgnorado.PRAZO_NAO_VENCIDO);
        }
        if (status == StatusVideo.AGUARDANDO_UPLOAD) {
            return mudar(StatusVideo.EXPIRADO, MotivoMudanca.UPLOAD_EXPIRADO, origem, null);
        }
        codigoErro = CodigoErro.TEMPO_ESGOTADO;
        return mudar(StatusVideo.FALHOU, MotivoMudanca.PROCESSAMENTO_EXPIRADO, origem, EventoAPublicar.VIDEO_FALHOU);
    }

    /**
     * T9. As guardas seguem a ordem do contrato; a posse (404) é conferida antes, na consulta.
     *
     * @param emAndamento vídeos em andamento do dono, contados com o usuário travado
     */
    public ResultadoTransicao reprocessar(int emAndamento, Origem origem, ParametrosVideo parametros) {
        if (status != StatusVideo.FALHOU) {
            throw new EstadoInvalidoException("Só é possível reprocessar um vídeo em FALHOU; este está em "
                    + status + ".");
        }
        if (codigoErro == CodigoErro.ARQUIVO_EXPIRADO) {
            throw new ArquivoExpiradoException("O arquivo original não está mais disponível.");
        }
        if (!codigoErro.reprocessavel()) {
            throw new ReprocessamentoNaoPermitidoException(
                    "O vídeo não atende às regras de envio; reprocessar não muda o resultado.");
        }
        if (!originalValeOSuficiente(origem.ocorridoEm(), parametros)) {
            throw new ArquivoExpiradoException("O arquivo original fica guardado até "
                    + validadeOriginal(parametros) + "; não há tempo para outra tentativa.");
        }
        if (emAndamento >= parametros.limiteEmAndamento()) {
            throw new LimiteEmAndamentoException("Você já tem " + parametros.limiteEmAndamento()
                    + " vídeos em andamento. Aguarde um deles terminar.");
        }
        tentativa++;
        codigoErro = null;
        correlationId = origem.correlationId();
        return mudar(StatusVideo.NA_FILA, MotivoMudanca.REPROCESSAMENTO_SOLICITADO, origem,
                EventoAPublicar.VIDEO_PRONTO_PARA_PROCESSAR);
    }

    /** Confere se o pacote de frames pode ser baixado e devolve a chave dele. Não muda o vídeo. */
    public String autorizarDownload(Instant agora, ParametrosVideo parametros) {
        if (status != StatusVideo.CONCLUIDO) {
            throw new EstadoInvalidoException("O vídeo está em " + status + "; o download só existe em CONCLUIDO.");
        }
        Instant expiraEm = concluidoEm.plus(parametros.retencao());
        if (agora.isAfter(expiraEm)) {
            throw new ArquivoExpiradoException("O pacote de frames ficou disponível até " + expiraEm + ".");
        }
        return chaveZip;
    }

    /** Até quando o pacote de frames pode ser baixado; só existe em CONCLUIDO. */
    public Optional<Instant> expiraEm(ParametrosVideo parametros) {
        return Optional.ofNullable(concluidoEm).map(c -> c.plus(parametros.retencao()));
    }

    /** Conta desde a criação: conservador, porque o envio acontece depois dela. */
    public Instant validadeOriginal(ParametrosVideo parametros) {
        return criadoEm.plus(parametros.retencao());
    }

    /** Se as regras do vídeo aceitam um reprocessamento agora (não considera o limite em andamento). */
    public boolean reprocessavel(Instant agora, ParametrosVideo parametros) {
        return status == StatusVideo.FALHOU && codigoErro.reprocessavel()
                && originalValeOSuficiente(agora, parametros);
    }

    private boolean originalValeOSuficiente(Instant agora, ParametrosVideo parametros) {
        return !agora.plus(parametros.validadeMinimaOriginal()).isAfter(validadeOriginal(parametros));
    }

    private boolean aguardandoResultado() {
        return status == StatusVideo.NA_FILA || status == StatusVideo.PROCESSANDO;
    }

    /** Guarda comum aos eventos de processamento: a tentativa vem antes de tudo. */
    private Optional<MotivoIgnorado> recusarEvento(int tentativaDoEvento) {
        if (tentativaDoEvento != tentativa) {
            return Optional.of(MotivoIgnorado.TENTATIVA_ANTIGA);
        }
        if (status.terminal() || status == StatusVideo.FALHOU) {
            return Optional.of(MotivoIgnorado.ESTADO_FINAL);
        }
        return Optional.empty();
    }

    private ResultadoTransicao mudar(StatusVideo para, MotivoMudanca motivo, Origem origem,
                                     EventoAPublicar evento) {
        StatusVideo de = status;
        status = para;
        atualizadoEm = origem.ocorridoEm();
        return new ResultadoTransicao.Aplicada(new MudancaStatus(de, para, motivo, codigoErro, tentativa,
                origem.correlationId(), origem.messageId(), origem.ocorridoEm()), Optional.ofNullable(evento));
    }

    private static ResultadoTransicao ignorada(MotivoIgnorado motivo) {
        return new ResultadoTransicao.Ignorada(motivo);
    }
}
