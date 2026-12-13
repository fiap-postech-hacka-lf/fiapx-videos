package br.com.fiap.soat.fiapx.videos.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** O relógio do sistema, com um adiantamento para vencer prazos sem esperar (F4-h). */
public class RelogioDeTeste extends Clock {

    private volatile Duration adiantamento = Duration.ZERO;

    public void avancar(Duration tempo) {
        adiantamento = adiantamento.plus(tempo);
    }

    public void zerar() {
        adiantamento = Duration.ZERO;
    }

    @Override
    public Instant instant() {
        return Instant.now().plus(adiantamento);
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zona) {
        return Clock.offset(Clock.system(zona), adiantamento);
    }
}
