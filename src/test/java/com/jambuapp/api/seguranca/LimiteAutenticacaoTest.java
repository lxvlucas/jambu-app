package com.jambuapp.api.seguranca;

import static org.assertj.core.api.Assertions.*;
import java.net.URI;
import java.time.*;
import com.jambuapp.api.autenticacao.AuthProperties;
import com.jambuapp.api.comum.JambuProperties;
import org.junit.jupiter.api.Test;

class LimiteAutenticacaoTest {
    final JanelaTentativasTest.Relogio clock = new JanelaTentativasTest.Relogio();
    final LimiteAutenticacao limite = new LimiteAutenticacao(clock, jambu(2, 3, Duration.ofMinutes(15)), auth(4, 1));

    @Test
    void limitaTentativasPorIpELiberaNovaJanela() {
        assertThat(limite.permitirIp("127.0.0.1")).isTrue();
        assertThat(limite.permitirIp("127.0.0.1")).isTrue();
        assertThat(limite.permitirIp("127.0.0.1")).isFalse();
        assertThat(limite.permitirIp("127.0.0.2")).isTrue();
        clock.agora = clock.agora.plusSeconds(60);
        assertThat(limite.permitirIp("127.0.0.1")).isTrue();
    }

    @Test
    void limitaPorContaMesmoComIpsDiferentesNaJanelaDaConta() {
        // O IP não entra na chave da conta: trocar de IP não renova as tentativas da conta.
        assertThat(limite.permitirConta("ana")).isTrue();
        assertThat(limite.permitirConta("ana")).isTrue();
        assertThat(limite.permitirConta("ana")).isTrue();
        assertThat(limite.permitirConta("ana")).isFalse();
        assertThat(limite.permitirConta("bia")).isTrue();
        clock.agora = clock.agora.plusSeconds(60);
        assertThat(limite.permitirConta("ana")).as("a janela da conta é de 15 min, não de 1").isFalse();
        clock.agora = clock.agora.plus(Duration.ofMinutes(15));
        assertThat(limite.permitirConta("ana")).isTrue();
    }

    @Test
    void contaBloqueadaInformaQuandoTentarDeNovo() {
        assertThat(limite.segundosParaNovaJanelaConta()).isBetween(1L, 900L);
    }

    @Test
    void refreshEReautenticacaoTemLimitesProprios() {
        for (int i = 0; i < 4; i++) assertThat(limite.permitirRefresh("10.0.0.1")).isTrue();
        assertThat(limite.permitirRefresh("10.0.0.1")).isFalse();
        assertThat(limite.permitirReautenticacao("10.0.0.1")).isTrue();
        assertThat(limite.permitirReautenticacao("10.0.0.1")).isFalse();
        assertThat(limite.permitirIp("10.0.0.1")).as("contadores independentes").isTrue();
    }

    static JambuProperties jambu(int porIp, int porConta, Duration janelaConta) {
        return new JambuProperties(20, 2000, porIp, porConta, janelaConta, URI.create("http://localhost/api/meals/"));
    }

    static AuthProperties auth(int refresh, int reautenticacao) {
        return new AuthProperties(Duration.ofMinutes(15), Duration.ofDays(30), Duration.ofDays(180), Duration.ofSeconds(30),
                Duration.ofMinutes(10), "", "", true, refresh, reautenticacao);
    }
}
