package br.com.fiap.soat.fiapx.videos.adapters.out.armazenamento;

import br.com.fiap.soat.fiapx.videos.application.video.port.ArmazenamentoPort;
import br.com.fiap.soat.fiapx.videos.domain.video.FormatoVideo;
import br.com.fiap.soat.fiapx.videos.domain.video.TamanhoArquivo;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;

import java.net.URI;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * URLs pré-assinadas do S3. O PUT assina {@code Content-Type}, {@code Content-Length} e {@code If-None-Match}
 * (F4-d): o S3 recusa um arquivo de outro tamanho (403) e um segundo envio pela mesma URL (412).
 */
@Component
public class S3ArmazenamentoAdapter implements ArmazenamentoPort {

    private final S3Presigner presigner;
    private final String bucket;
    private final Duration validade;

    public S3ArmazenamentoAdapter(S3Presigner presigner,
                                  @Value("${fiapx.videos.bucket}") String bucket,
                                  @Value("${fiapx.videos.validade-url}") Duration validade) {
        if (bucket.isBlank()) {
            throw new IllegalStateException("fiapx.videos.bucket é obrigatória (VIDEOS_BUCKET)");
        }
        this.presigner = presigner;
        this.bucket = bucket;
        this.validade = validade;
    }

    @Override
    public InstrucoesUpload emitirUpload(String chave, FormatoVideo formato, TamanhoArquivo tamanho) {
        PutObjectRequest objeto = PutObjectRequest.builder()
                .bucket(bucket)
                .key(chave)
                .contentType(formato.contentType())
                .contentLength(tamanho.bytes())
                .ifNoneMatch("*")
                .build();
        PresignedPutObjectRequest assinado =
                presigner.presignPutObject(r -> r.signatureDuration(validade).putObjectRequest(objeto));

        // O Content-Length fica de fora: o navegador o põe sozinho, a partir do arquivo
        Map<String, String> cabecalhos = new LinkedHashMap<>();
        cabecalhos.put("Content-Type", formato.contentType());
        cabecalhos.put("If-None-Match", "*");
        return new InstrucoesUpload("PUT", URI.create(assinado.url().toExternalForm()), cabecalhos,
                assinado.expiration());
    }

    /** O nome do arquivo do usuário não entra no cabeçalho: evitaria injeção só com escape (F4-m, TM-04). */
    @Override
    public UrlAssinada emitirDownload(String chave, UUID videoId) {
        GetObjectRequest objeto = GetObjectRequest.builder()
                .bucket(bucket)
                .key(chave)
                .responseContentDisposition("attachment; filename=\"frames-" + videoId + ".zip\"")
                .build();
        PresignedGetObjectRequest assinado =
                presigner.presignGetObject(r -> r.signatureDuration(validade).getObjectRequest(objeto));
        return new UrlAssinada(URI.create(assinado.url().toExternalForm()), assinado.expiration());
    }
}
