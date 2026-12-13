package br.com.fiap.soat.fiapx.videos.adapters.in.web;

import br.com.fiap.soat.fiapx.videos.application.video.ConsultarVideosUseCase;
import br.com.fiap.soat.fiapx.videos.application.video.ObterDownloadUseCase;
import br.com.fiap.soat.fiapx.videos.application.video.ReprocessarVideoUseCase;
import br.com.fiap.soat.fiapx.videos.application.video.SolicitarUploadUseCase;
import br.com.fiap.soat.fiapx.videos.application.video.SolicitarUploadUseCase.UploadEmitido;
import br.com.fiap.soat.fiapx.videos.application.video.port.ArmazenamentoPort.UrlAssinada;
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

    @PostMapping
    public ResponseEntity<VideoDtos.UploadEmitidoResposta> solicitar(
            @Valid @RequestBody VideoDtos.SolicitacaoUpload pedido) {
        UploadEmitido emitido = solicitarUpload.executar(pedido.nomeArquivo(), pedido.tamanhoBytes());
        return ResponseEntity.created(URI.create(ROTA + "/" + emitido.video().getId()))
                .body(VideoDtos.UploadEmitidoResposta.de(emitido));
    }

    @GetMapping
    public VideoDtos.PaginaVideos listar(
            @RequestParam(defaultValue = "0") @Min(0) int pagina,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int tamanho) {
        return mapper.pagina(consultarVideos.listar(pagina, tamanho), pagina, tamanho);
    }

    /** O id chega como texto: um que não é UUID é um vídeo que não existe (404), e não um 400 (TM-03). */
    @GetMapping("/{id}")
    public VideoDtos.VideoDetalhe detalhar(@PathVariable String id) {
        return mapper.detalhe(consultarVideos.detalhar(id));
    }

    @GetMapping("/{id}/download")
    public VideoDtos.Download baixar(@PathVariable String id) {
        UrlAssinada url = obterDownload.executar(id);
        return new VideoDtos.Download(url.url(), url.expiraEm());
    }

    @PostMapping("/{id}/reprocessar")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public VideoDtos.VideoResumo reprocessar(@PathVariable String id) {
        return mapper.resumo(reprocessarVideo.executar(id));
    }
}
