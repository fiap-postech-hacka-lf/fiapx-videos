package br.com.fiap.soat.fiapx.videos.application.mensageria;

import java.time.Instant;

/** Remove o que a mensageria já não precisa guardar. */
public interface LimpezaMensageriaPort {

    /** Só as já publicadas: a pendente fica, por mais antiga que seja. */
    int apagarPublicadasAntesDe(Instant instante);

    /** Os registros de idempotência. */
    int apagarProcessadasAntesDe(Instant instante);
}
