package com.jambuapp.api.seguranca;

import java.time.Clock;
import java.time.Duration;
import com.jambuapp.api.autenticacao.AuthProperties;
import com.jambuapp.api.comum.Hash;
import com.jambuapp.api.comum.JambuProperties;
import org.springframework.stereotype.Component;

/**
 * Limites de autenticação em memória, por instância. O IP chega já resolvido pelo servidor
 * (RemoteIpValve, só quando JAMBU_FORWARD_HEADERS=native); aqui nunca se lê X-Forwarded-For.
 */
@Component
public class LimiteAutenticacao {
    static final int CAPACIDADE = 10_000;
    private static final Duration MINUTO = Duration.ofMinutes(1);
    private final JanelaTentativas porIp;
    private final JanelaTentativas porConta;
    private final JanelaTentativas refresh;
    private final JanelaTentativas reautenticacao;

    public LimiteAutenticacao(Clock clock, JambuProperties jambu, AuthProperties auth) {
        this.porIp = new JanelaTentativas(clock, jambu.limiteAutenticacaoMinuto(), MINUTO, CAPACIDADE);
        this.porConta = new JanelaTentativas(clock, jambu.limiteLoginConta(), jambu.janelaLoginConta(), CAPACIDADE);
        this.refresh = new JanelaTentativas(clock, auth.limiteRefreshMinuto(), MINUTO, CAPACIDADE);
        this.reautenticacao = new JanelaTentativas(clock, auth.limiteReautenticacaoMinuto(), MINUTO, CAPACIDADE);
    }

    public boolean permitirIp(String ip) { return porIp.permitir(ip); }

    /** Recebe o identificador já normalizado; guarda só o hash, nunca e-mail/username em claro. */
    public boolean permitirConta(String identificadorNormalizado) {
        return porConta.permitir(Hash.sha256(identificadorNormalizado));
    }

    public long segundosParaNovaJanelaConta() { return porConta.segundosParaNovaJanela(); }

    public boolean permitirRefresh(String ip) { return refresh.permitir(ip); }

    public boolean permitirReautenticacao(String ip) { return reautenticacao.permitir(ip); }
}
