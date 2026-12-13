package br.com.fiap.soat.fiapx.videos.adapters.out.persistence.video;

import br.com.fiap.soat.fiapx.videos.domain.video.CodigoErro;
import br.com.fiap.soat.fiapx.videos.domain.video.StatusVideo;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "videos")
public class VideoEntity {

    @Id
    private UUID id;

    @Column(name = "usuario_id", nullable = false, length = 64)
    private String usuarioId;

    @Column(name = "nome_arquivo", nullable = false)
    private String nomeArquivo;

    /** A extensão em minúsculas, como na chave do S3. */
    @Column(nullable = false, length = 10)
    private String formato;

    @Column(name = "tamanho_bytes", nullable = false)
    private long tamanhoBytes;

    @Column(name = "chave_video", nullable = false, length = 512)
    private String chaveVideo;

    @Column(name = "chave_zip", length = 512)
    private String chaveZip;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private StatusVideo status;

    @Enumerated(EnumType.STRING)
    @Column(name = "codigo_erro", length = 40)
    private CodigoErro codigoErro;

    @Column(nullable = false)
    private int tentativa;

    @Column(name = "qtd_frames")
    private Integer qtdFrames;

    @Column(name = "duracao_segundos", precision = 8, scale = 2)
    private BigDecimal duracaoSegundos;

    @Column(name = "tamanho_zip_bytes")
    private Long tamanhoZipBytes;

    @Column(name = "correlation_id", nullable = false, length = 100)
    private String correlationId;

    @Column(name = "criado_em", nullable = false)
    private Instant criadoEm;

    @Column(name = "atualizado_em", nullable = false)
    private Instant atualizadoEm;

    @Column(name = "concluido_em")
    private Instant concluidoEm;

    /** Nulo num vídeo novo: é como o JPA decide entre inserir e atualizar. */
    @Version
    private Long version;
}
