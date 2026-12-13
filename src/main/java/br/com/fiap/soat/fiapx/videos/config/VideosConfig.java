package br.com.fiap.soat.fiapx.videos.config;

import br.com.fiap.soat.fiapx.videos.domain.video.ParametrosVideo;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/** Limites e prazos do vídeo ({@code fiapx.videos.*}) entregues ao domínio num só objeto. */
@Configuration
public class VideosConfig {

    @Bean
    public ParametrosVideo parametrosVideo(
            @Value("${fiapx.videos.retencao}") Duration retencao,
            @Value("${fiapx.videos.reconciliacao.prazo-upload}") Duration prazoUpload,
            @Value("${fiapx.videos.reconciliacao.prazo-fila}") Duration prazoFila,
            @Value("${fiapx.videos.reconciliacao.prazo-processamento}") Duration prazoProcessamento,
            @Value("${fiapx.videos.limite-em-andamento}") int limiteEmAndamento,
            @Value("${fiapx.videos.reprocessamento.validade-minima-original}") Duration validadeMinimaOriginal) {
        return new ParametrosVideo(retencao, prazoUpload, prazoFila, prazoProcessamento, limiteEmAndamento,
                validadeMinimaOriginal);
    }
}
