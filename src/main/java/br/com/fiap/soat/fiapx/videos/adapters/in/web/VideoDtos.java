package br.com.fiap.soat.fiapx.videos.adapters.in.web;

import br.com.fiap.soat.fiapx.videos.application.video.SolicitarUploadUseCase.UploadEmitido;
import br.com.fiap.soat.fiapx.videos.application.video.port.ArmazenamentoPort.InstrucoesUpload;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Corpos da API, espelhando os schemas do OpenAPI. */
public final class VideoDtos {

    private VideoDtos() {
    }

    /** O {@code contentType} é só informativo: o assinado sai da extensão. */
    public record SolicitacaoUpload(
            @NotBlank @Size(max = 255) String nomeArquivo,
            @NotNull @Min(1) Long tamanhoBytes,
            @Size(max = 100) String contentType) {
    }

    public record Upload(String metodo, URI url, Map<String, String> cabecalhos, Instant expiraEm) {
    }

    public record UploadEmitidoResposta(UUID videoId, String status, Upload upload) {

        static UploadEmitidoResposta de(UploadEmitido emitido) {
            InstrucoesUpload u = emitido.upload();
            return new UploadEmitidoResposta(emitido.video().getId(), emitido.video().getStatus().name(),
                    new Upload(u.metodo(), u.url(), u.cabecalhos(), u.expiraEm()));
        }
    }

    /** Campos opcionais ausentes são omitidos, nunca {@code null}. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record VideoResumo(UUID id, String nomeArquivo, long tamanhoBytes, String status, String codigoErro,
                              int tentativa, Instant criadoEm, Instant atualizadoEm, Integer qtdFrames,
                              Instant expiraEm) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record VideoDetalhe(UUID id, String nomeArquivo, long tamanhoBytes, String status, String codigoErro,
                               int tentativa, Instant criadoEm, Instant atualizadoEm, Integer qtdFrames,
                               Instant expiraEm, String formato, boolean reprocessavel,
                               BigDecimal duracaoSegundos, Long tamanhoZipBytes, Instant concluidoEm,
                               List<Mudanca> historico) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Mudanca(String de, String para, String motivo, String codigoErro, int tentativa,
                          Instant ocorridoEm) {
    }

    public record PaginaVideos(List<VideoResumo> itens, int pagina, int tamanho, long total) {
    }

    public record Download(URI url, Instant expiraEm) {
    }
}
