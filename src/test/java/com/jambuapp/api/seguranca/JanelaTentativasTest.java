package com.jambuapp.api.seguranca;

import static org.assertj.core.api.Assertions.*;
import java.time.*;
import org.junit.jupiter.api.Test;

class JanelaTentativasTest {
    @Test
    void limitaPorChaveELiberaNaJanelaSeguinte() {
        var clock = new Relogio();
        var janela = new JanelaTentativas(clock, 2, Duration.ofMinutes(1), 100);
        assertThat(janela.permitir("a")).isTrue();
        assertThat(janela.permitir("a")).isTrue();
        assertThat(janela.permitir("a")).isFalse();
        assertThat(janela.permitir("b")).isTrue();
        clock.agora = clock.agora.plusSeconds(60);
        assertThat(janela.permitir("a")).isTrue();
    }

    @Test
    void mapaCheioAceitaClienteNovoDespejandoOMaisAntigo() {
        var janela = new JanelaTentativas(new Relogio(), 1, Duration.ofMinutes(1), 2);
        assertThat(janela.permitir("a")).isTrue();
        assertThat(janela.permitir("b")).isTrue();
        assertThat(janela.permitir("c")).isTrue();     // antes: negado com o mapa cheio (DoS)
        assertThat(janela.quantidadeChaves()).isEqualTo(2);
        assertThat(janela.permitir("b")).isFalse();    // "b" seguiu contado; "a" foi o despejado
        assertThat(janela.permitir("a")).isTrue();
    }

    @Test
    void entradasDeJanelasVencidasSaemDoMapa() {
        var clock = new Relogio();
        var janela = new JanelaTentativas(clock, 5, Duration.ofMinutes(1), 100);
        janela.permitir("a");
        janela.permitir("b");
        clock.agora = clock.agora.plusSeconds(60);
        janela.permitir("c");
        assertThat(janela.quantidadeChaves()).isEqualTo(1);
    }

    @Test
    void rejeitaParametrosQueDesligariamOLimite() {
        var clock = new Relogio();
        assertThatIllegalArgumentException().isThrownBy(() -> new JanelaTentativas(clock, 0, Duration.ofMinutes(1), 10));
        assertThatIllegalArgumentException().isThrownBy(() -> new JanelaTentativas(clock, 1, Duration.ZERO, 10));
        assertThatIllegalArgumentException().isThrownBy(() -> new JanelaTentativas(clock, 1, Duration.ofMillis(500), 10));
        assertThatIllegalArgumentException().isThrownBy(() -> new JanelaTentativas(clock, 1, Duration.ofMinutes(1), 0));
    }

    static class Relogio extends Clock {
        Instant agora = Instant.parse("2026-11-30T12:00:00Z");
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return Clock.fixed(agora, zone); }
        @Override public Instant instant() { return agora; }
    }
}
