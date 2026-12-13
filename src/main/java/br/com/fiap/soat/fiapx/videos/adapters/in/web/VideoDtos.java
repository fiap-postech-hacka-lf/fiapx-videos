package br.com.fiap.soat.fiapx.videos.adapters.in.web;

import br.com.fiap.soat.fiapx.videos.application.video.SolicitarUploadUseCase.UploadEmitido;
import br.com.fiap.soat.fiapx.videos.application.video.port.ArmazenamentoPort.InstrucoesUpload;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.net.URI;
import java.time.Instant;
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
}
