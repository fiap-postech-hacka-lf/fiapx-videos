package br.com.fiap.soat.fiapx.videos.adapters.out.persistence.video;

import br.com.fiap.soat.fiapx.videos.domain.video.CodigoErro;
import br.com.fiap.soat.fiapx.videos.domain.video.StatusVideo;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "historico_status_video")
public class HistoricoStatusEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "video_id", nullable = false)
    private UUID videoId;

    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private StatusVideo de;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private StatusVideo para;

    /** O nome do gatilho, como a API devolve. */
    @Column(nullable = false, length = 60)
    private String motivo;

    @Enumerated(EnumType.STRING)
    @Column(name = "codigo_erro", length = 40)
    private CodigoErro codigoErro;

    @Column(nullable = false)
    private int tentativa;

    @Column(name = "correlation_id", nullable = false, length = 100)
    private String correlationId;

    @Column(name = "message_id")
    private UUID messageId;

    @Column(name = "ocorrido_em", nullable = false)
    private Instant ocorridoEm;
}
