package br.com.fiap.soat.fiapx.videos.adapters.out.persistence.mensageria;

import br.com.fiap.soat.fiapx.videos.application.mensageria.LimpezaMensageriaPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;

@Component
public class LimpezaMensageriaSqlAdapter implements LimpezaMensageriaPort {

    private final JdbcTemplate jdbc;

    public LimpezaMensageriaSqlAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public int apagarPublicadasAntesDe(Instant instante) {
        // Pendente tem publicado_em nulo, que não é menor que nada
        return jdbc.update("delete from outbox where publicado_em < ?", Timestamp.from(instante));
    }

    @Override
    public int apagarProcessadasAntesDe(Instant instante) {
        return jdbc.update("delete from mensagem_processada where processada_em < ?", Timestamp.from(instante));
    }
}
