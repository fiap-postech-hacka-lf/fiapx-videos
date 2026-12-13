package br.com.fiap.soat.fiapx.videos.adapters.in.web;

import br.com.fiap.soat.fiapx.videos.application.video.SolicitarUploadUseCase;
import br.com.fiap.soat.fiapx.videos.application.video.SolicitarUploadUseCase.UploadEmitido;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

/** API do usuário (contrato {@code videos.openapi.yaml}). */
@RestController
@RequestMapping(VideosController.ROTA)
public class VideosController {

    static final String ROTA = "/api/videos";

    private final SolicitarUploadUseCase solicitarUpload;

    public VideosController(SolicitarUploadUseCase solicitarUpload) {
        this.solicitarUpload = solicitarUpload;
    }

    @PostMapping
    public ResponseEntity<VideoDtos.UploadEmitidoResposta> solicitar(
            @Valid @RequestBody VideoDtos.SolicitacaoUpload pedido) {
        UploadEmitido emitido = solicitarUpload.executar(pedido.nomeArquivo(), pedido.tamanhoBytes());
        return ResponseEntity.created(URI.create(ROTA + "/" + emitido.video().getId()))
                .body(VideoDtos.UploadEmitidoResposta.de(emitido));
    }
}
