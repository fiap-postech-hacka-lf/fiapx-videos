package br.com.fiap.soat.fiapx.videos.adapters.in.web.security;

import br.com.fiap.soat.fiapx.videos.application.video.port.UsuarioAutenticadoPort;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.stereotype.Component;

@Component
public class UsuarioAutenticadoAdapter implements UsuarioAutenticadoPort {

    @Override
    public String usuarioId() {
        return UsuarioAutenticado.atual()
                .orElseThrow(() -> new AuthenticationCredentialsNotFoundException("Requisição sem usuário"))
                .sub();
    }
}
