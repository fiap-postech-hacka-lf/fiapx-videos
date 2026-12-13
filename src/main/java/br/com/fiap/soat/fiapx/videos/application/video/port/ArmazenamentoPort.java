package br.com.fiap.soat.fiapx.videos.application.video.port;

import br.com.fiap.soat.fiapx.videos.domain.video.FormatoVideo;
import br.com.fiap.soat.fiapx.videos.domain.video.TamanhoArquivo;

import java.net.URI;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** Armazenamento dos arquivos. A API nunca trafega o arquivo: só entrega URLs assinadas (ADR-H-03). */
public interface ArmazenamentoPort {

    /**
     * Como o navegador envia o arquivo original.
     *
     * @param cabecalhos os que o cliente precisa enviar exatamente assim
     * @param expiraEm   até quando o envio pode começar
     */
    record InstrucoesUpload(String metodo, URI url, Map<String, String> cabecalhos, Instant expiraEm) {
    }

    /** URL que dá acesso a um arquivo até {@code expiraEm}. Nunca vai para log (TM-04). */
    record UrlAssinada(URI url, Instant expiraEm) {
    }

    InstrucoesUpload emitirUpload(String chave, FormatoVideo formato, TamanhoArquivo tamanho);

    /** Download do pacote de frames de um vídeo, como anexo. */
    UrlAssinada emitirDownload(String chave, UUID videoId);
}
