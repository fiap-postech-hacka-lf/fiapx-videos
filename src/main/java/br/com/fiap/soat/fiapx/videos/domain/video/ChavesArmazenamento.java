package br.com.fiap.soat.fiapx.videos.domain.video;

import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Chaves do bucket (modelo-de-dados.md, seção 5). Cada prefixo tem um único contexto que o escreve. */
public final class ChavesArmazenamento {

    /** O mesmo padrão de {@code chaveVideo} do contrato VideoProntoParaProcessar: sem "..", "/" a mais. */
    private static final Pattern CHAVE_VIDEO = Pattern.compile("videos/([A-Za-z0-9-]{1,64})/"
            + "([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})/original\\.(mp4|mov|avi|mkv|webm)");

    /** Partes de uma chave de arquivo original. */
    public record ChaveVideo(String usuarioId, UUID videoId, FormatoVideo formato) {
    }

    private ChavesArmazenamento() {
    }

    public static String video(String usuarioId, UUID videoId, FormatoVideo formato) {
        return "videos/" + usuarioId + "/" + videoId + "/original." + formato.extensao();
    }

    public static String zip(String usuarioId, UUID videoId) {
        return "zips/" + usuarioId + "/" + videoId + "/frames.zip";
    }

    /** Vazio quando a chave não é a de um arquivo original (ex.: a do ObjectCreated veio de fora do padrão). */
    public static Optional<ChaveVideo> analisar(String chave) {
        if (chave == null) {
            return Optional.empty();
        }
        Matcher m = CHAVE_VIDEO.matcher(chave);
        if (!m.matches()) {
            return Optional.empty();
        }
        return Optional.of(new ChaveVideo(m.group(1), UUID.fromString(m.group(2)),
                FormatoVideo.daExtensao(m.group(3))));
    }
}
