package br.com.fiap.soat.fiapx.videos.domain.video;

/** Por que um gatilho não mudou o vídeo. Vai para o log e para as métricas. */
public enum MotivoIgnorado {
    /** Evento de uma tentativa que não é a atual. */
    TENTATIVA_ANTIGA,
    /** O vídeo já saiu do fluxo (CONCLUIDO, FALHOU ou EXPIRADO). */
    ESTADO_FINAL,
    /** ProcessamentoConcluido depois de FALHOU: algo anormal aconteceu com relógio, fila ou worker. */
    RESULTADO_TARDIO,
    /** Entrega repetida ou gatilho que o estado atual não espera. */
    FORA_DE_ORDEM,
    /** A reconciliação chegou antes do prazo. */
    PRAZO_NAO_VENCIDO
}
