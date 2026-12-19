package br.com.fiap.soat.fiapx.videos.adapters.in.web;

import br.com.fiap.soat.fiapx.videos.application.video.ConsultarVideosUseCase;
import br.com.fiap.soat.fiapx.videos.application.video.ObterDownloadUseCase;
import br.com.fiap.soat.fiapx.videos.application.video.ReprocessarVideoUseCase;
import br.com.fiap.soat.fiapx.videos.application.video.SolicitarUploadUseCase;
import br.com.fiap.soat.fiapx.videos.application.video.SolicitarUploadUseCase.UploadEmitido;
import br.com.fiap.soat.fiapx.videos.application.video.port.ArmazenamentoPort.UrlAssinada;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

/** API do usuário (contrato {@code videos.openapi.yaml}). */
@Tag(name = "Vídeos", description = "Upload, consulta, download e reprocessamento. Contrato oficial: videos.openapi.yaml do fiapx-arquitetura")
@RestController
@RequestMapping(VideosController.ROTA)
public class VideosController {

    static final String ROTA = "/api/videos";

    private final SolicitarUploadUseCase solicitarUpload;
    private final ConsultarVideosUseCase consultarVideos;
    private final ObterDownloadUseCase obterDownload;
    private final ReprocessarVideoUseCase reprocessarVideo;
    private final VideoWebMapper mapper;

    public VideosController(SolicitarUploadUseCase solicitarUpload, ConsultarVideosUseCase consultarVideos,
                            ObterDownloadUseCase obterDownload, ReprocessarVideoUseCase reprocessarVideo,
                            VideoWebMapper mapper) {
        this.solicitarUpload = solicitarUpload;
        this.consultarVideos = consultarVideos;
        this.obterDownload = obterDownload;
        this.reprocessarVideo = reprocessarVideo;
        this.mapper = mapper;
    }

    @Operation(summary = "Solicitar upload de um vídeo (URL pré-assinada PUT)", responses = {@ApiResponse(responseCode = "201"), @ApiResponse(responseCode = "400"), @ApiResponse(responseCode = "401"), @ApiResponse(responseCode = "409"), @ApiResponse(responseCode = "413"), @ApiResponse(responseCode = "429")})
    @PostMapping
    public ResponseEntity<VideoDtos.UploadEmitidoResposta> solicitar(
            @Valid @RequestBody VideoDtos.SolicitacaoUpload pedido) {
        UploadEmitido emitido = solicitarUpload.executar(pedido.nomeArquivo(), pedido.tamanhoBytes());
        return ResponseEntity.created(URI.create(ROTA + "/" + emitido.video().getId()))
                .body(VideoDtos.UploadEmitidoResposta.de(emitido));
    }

    @Operation(summary = "Listar meus vídeos", responses = {@ApiResponse(responseCode = "200"), @ApiResponse(responseCode = "400"), @ApiResponse(responseCode = "401")})
    @GetMapping
    public VideoDtos.PaginaVideos listar(
            @RequestParam(defaultValue = "0") @Min(0) int pagina,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int tamanho) {
        return mapper.pagina(consultarVideos.listar(pagina, tamanho), pagina, tamanho);
    }

    /** O id chega como texto: um que não é UUID é um vídeo que não existe (404), e não um 400 (TM-03). */
    @Operation(summary = "Detalhe do vídeo, com o histórico", responses = {@ApiResponse(responseCode = "200"), @ApiResponse(responseCode = "401"), @ApiResponse(responseCode = "404")})
    @GetMapping("/{id}")
    public VideoDtos.VideoDetalhe detalhar(@PathVariable String id) {
        return mapper.detalhe(consultarVideos.detalhar(id));
    }

    @Operation(summary = "URL de download do pacote de frames", responses = {@ApiResponse(responseCode = "200"), @ApiResponse(responseCode = "401"), @ApiResponse(responseCode = "404"), @ApiResponse(responseCode = "409"), @ApiResponse(responseCode = "410")})
    @GetMapping("/{id}/download")
    public VideoDtos.Download baixar(@PathVariable String id) {
        UrlAssinada url = obterDownload.executar(id);
        return new VideoDtos.Download(url.url(), url.expiraEm());
    }

    @Operation(summary = "Reprocessar um vídeo que falhou", responses = {@ApiResponse(responseCode = "202"), @ApiResponse(responseCode = "401"), @ApiResponse(responseCode = "404"), @ApiResponse(responseCode = "409"), @ApiResponse(responseCode = "410")})
    @PostMapping("/{id}/reprocessar")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public VideoDtos.VideoResumo reprocessar(@PathVariable String id) {
        return mapper.resumo(reprocessarVideo.executar(id));
    }
}
