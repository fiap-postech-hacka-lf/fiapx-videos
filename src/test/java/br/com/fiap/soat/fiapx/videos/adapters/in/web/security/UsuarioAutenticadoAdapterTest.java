package br.com.fiap.soat.fiapx.videos.adapters.in.web.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UsuarioAutenticadoAdapterTest {

    private final UsuarioAutenticadoAdapter adapter = new UsuarioAutenticadoAdapter();

    @AfterEach
    void limparContexto() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void usuarioIdEhOSubDoToken() {
        Jwt jwt = Jwt.withTokenValue("t").header("alg", "RS256").subject("usuario-123").build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));

        assertThat(adapter.usuarioId()).isEqualTo("usuario-123");
    }

    @Test
    void semAutenticacaoEhErro() {
        assertThatThrownBy(adapter::usuarioId).isInstanceOf(AuthenticationCredentialsNotFoundException.class);
    }
}
