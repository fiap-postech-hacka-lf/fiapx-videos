package br.com.fiap.soat.fiapx.videos.domain.video;

/** Nome dado pelo usuário: só para exibição e e-mail, nunca entra numa chave do S3. */
public record NomeArquivo(String valor) {

    public static final int TAMANHO_MAXIMO = 255;

    public NomeArquivo {
        if (valor == null || valor.isBlank() || valor.length() > TAMANHO_MAXIMO) {
            throw new IllegalArgumentException("Nome de arquivo deve ter de 1 a " + TAMANHO_MAXIMO + " caracteres");
        }
    }

    /** O que vem depois do último ponto; sem ponto, o formato não é suportado. */
    public FormatoVideo formato() {
        int ponto = valor.lastIndexOf('.');
        return FormatoVideo.daExtensao(ponto < 0 ? "" : valor.substring(ponto + 1));
    }
}
