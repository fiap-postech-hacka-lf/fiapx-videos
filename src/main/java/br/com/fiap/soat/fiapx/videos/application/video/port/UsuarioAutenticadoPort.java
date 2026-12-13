package br.com.fiap.soat.fiapx.videos.application.video.port;

/** Quem faz a requisição. */
public interface UsuarioAutenticadoPort {

    /** O {@code sub} do access token: é o {@code usuarioId} dono dos vídeos. Não há e-mail (QD-03). */
    String usuarioId();
}
