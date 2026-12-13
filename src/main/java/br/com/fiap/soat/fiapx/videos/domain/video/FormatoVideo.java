package br.com.fiap.soat.fiapx.videos.domain.video;

import br.com.fiap.soat.fiapx.videos.domain.exception.FormatoNaoSuportadoException;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

/** Formatos aceitos (RP02). O Content-Type assinado sai daqui, nunca do que o navegador informa. */
public enum FormatoVideo {
    MP4("video/mp4"),
    MOV("video/quicktime"),
    AVI("video/x-msvideo"),
    MKV("video/x-matroska"),
    WEBM("video/webm");

    private final String contentType;

    FormatoVideo(String contentType) {
        this.contentType = contentType;
    }

    public String contentType() {
        return contentType;
    }

    /** Extensão em minúsculas, usada na chave do S3 e no banco. */
    public String extensao() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static FormatoVideo daExtensao(String extensao) {
        return Arrays.stream(values())
                .filter(f -> f.extensao().equalsIgnoreCase(extensao))
                .findFirst()
                .orElseThrow(() -> new FormatoNaoSuportadoException(
                        "Extensão não aceita. Formatos aceitos: " + aceitos() + "."));
    }

    private static String aceitos() {
        return Arrays.stream(values()).map(FormatoVideo::extensao).collect(Collectors.joining(", "));
    }
}
