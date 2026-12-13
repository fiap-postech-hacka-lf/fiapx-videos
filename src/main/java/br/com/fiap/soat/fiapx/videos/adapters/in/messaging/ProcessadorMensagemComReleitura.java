package br.com.fiap.soat.fiapx.videos.adapters.in.messaging;

import br.com.fiap.soat.fiapx.videos.application.mensageria.MensagemEnvelope;
import br.com.fiap.soat.fiapx.videos.application.mensageria.ProcessadorMensagem;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Component;

/**
 * Quem perde o lock otimista (duas réplicas com eventos do mesmo vídeo) relê e reaplica a regra uma vez
 * (estados-do-video.md, seção 4.2). Fica por fora do processador porque a releitura precisa de outra
 * transação: a primeira já foi desfeita, junto com o registro do messageId. A segunda falha devolve a mensagem
 * à fila.
 */
@Slf4j
@Primary
@Component
public class ProcessadorMensagemComReleitura implements ProcessadorMensagem {

    private final ProcessadorMensagem processador;

    public ProcessadorMensagemComReleitura(@Qualifier("processadorMensagemSql") ProcessadorMensagem processador) {
        this.processador = processador;
    }

    @Override
    public void processar(MensagemEnvelope envelope) {
        try {
            processador.processar(envelope);
        } catch (OptimisticLockingFailureException e) {
            log.atInfo().addKeyValue("event", "mensagem_reaplicada")
                    .addKeyValue("tipo", envelope.type())
                    .log("O vídeo mudou durante o processamento; reaplicando");
            processador.processar(envelope);
        }
    }
}
