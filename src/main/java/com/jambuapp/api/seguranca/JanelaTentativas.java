package com.jambuapp.api.seguranca;

import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Conta tentativas por chave em janelas fixas, só em memória (vale por instância da API).
 * Memória limitada: na virada da janela tudo expira; com o mapa cheio, a chave usada há mais
 * tempo é despejada. Despejar (falhar aberto para uma chave antiga) é preferível a negar todo
 * cliente novo, que transformava o limite em DoS.
 */
public class JanelaTentativas {
    private final Clock clock;
    private final int limite;
    private final long janelaSegundos;
    private final Map<String, int[]> tentativas;
    private long janelaAtual = Long.MIN_VALUE;

    public JanelaTentativas(Clock clock, int limite, Duration janela, int capacidade) {
        if (limite < 1) throw new IllegalArgumentException("O limite de tentativas deve ser positivo.");
        if (janela == null || janela.toSeconds() < 1) throw new IllegalArgumentException("A janela deve ter ao menos 1 segundo.");
        if (capacidade < 1) throw new IllegalArgumentException("A capacidade deve ser positiva.");
        this.clock = clock;
        this.limite = limite;
        this.janelaSegundos = janela.toSeconds();
        // accessOrder=true: a ordem de iteração vai da chave menos recentemente usada à mais recente.
        this.tentativas = new LinkedHashMap<>(16, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<String, int[]> maisAntiga) {
                return size() > capacidade;
            }
        };
    }

    /** Registra a tentativa e diz se ela ainda cabe no limite da janela atual. */
    public synchronized boolean permitir(String chave) {
        long janela = clock.instant().getEpochSecond() / janelaSegundos;
        if (janela != janelaAtual) {
            tentativas.clear();
            janelaAtual = janela;
        }
        int[] contador = tentativas.computeIfAbsent(chave, k -> new int[1]);
        if (contador[0] < Integer.MAX_VALUE) contador[0]++;
        return contador[0] <= limite;
    }

    /** Segundos até a próxima janela, para o cabeçalho Retry-After. */
    public long segundosParaNovaJanela() {
        long agora = clock.instant().getEpochSecond();
        return janelaSegundos - (agora % janelaSegundos);
    }

    /** Para os testes de memória limitada. */
    synchronized int quantidadeChaves() { return tentativas.size(); }
}
