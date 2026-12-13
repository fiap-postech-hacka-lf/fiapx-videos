package br.com.fiap.soat.fiapx.videos.support;

import br.com.fiap.soat.fiapx.videos.application.video.port.UsuarioAutenticadoPort;
import br.com.fiap.soat.fiapx.videos.contratos.ContratoApi;
import br.com.fiap.soat.fiapx.videos.domain.exception.RegraNegocioException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcBuilderCustomizer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Beans de teste do contexto compartilhado pelos ITs (ver {@link IntegracaoTest}). */
@TestConfiguration(proxyBeanMethods = false)
public class ComponentesDeTeste {

    /** Sem adiantamento, é o relógio do sistema; o BDD adianta para vencer prazos. */
    @Bean
    @Primary
    RelogioDeTeste relogioDeTeste() {
        return new RelogioDeTeste();
    }

    /** Toda resposta que um IT recebe de uma rota do contrato é conferida contra o OpenAPI. */
    @Bean
    MockMvcBuilderCustomizer conferirContratoDaApi() {
        return builder -> builder.alwaysDo(ContratoApi::conferir);
    }

    @Bean
    HandlerDeTeste handlerDeTeste() {
        return new HandlerDeTeste();
    }

    /** Rotas usadas pelos ITs de segurança e de erros (registradas por ser classe membro desta configuração). */
    @RestController
    static class RotaDeTeste {

        private final UsuarioAutenticadoPort usuarioAutenticado;

        RotaDeTeste(UsuarioAutenticadoPort usuarioAutenticado) {
            this.usuarioAutenticado = usuarioAutenticado;
        }

        record Pedido(@NotBlank String nome) {
        }

        @GetMapping("/teste/usuario")
        String usuario() {
            return usuarioAutenticado.usuarioId();
        }

        @PostMapping("/teste/pedidos")
        void pedido(@Valid @RequestBody Pedido pedido) {
            throw new RegraNegocioException("ESTADO_INVALIDO", "Pedido " + pedido.nome() + " não permitido");
        }

        @GetMapping("/teste/paginas")
        int pagina(@RequestParam @Min(1) int numero) {
            return numero;
        }
    }
}
