package com.jambuapp.api.meal;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import com.jambuapp.api.comum.RegraNegocioException;

/**
 * Cursor das listas ordenadas por contagem (ex.: "Mais curtidas"): a posição na lista. Opaco como o
 * {@link CursorMeal}, com prefixo próprio: um cursor de outra ordem dá 400 em vez de pular posts.
 */
final class CursorPosicao {
    private static final String PREFIXO = "posicao|";
    private static final int MAXIMA = 10_000;
    private CursorPosicao() {}

    static int ler(String valor) {
        if (valor == null) return 0;
        try {
            if (valor.length() > 40) throw new IllegalArgumentException();
            String texto = new String(Base64.getUrlDecoder().decode(valor), StandardCharsets.UTF_8);
            if (!texto.startsWith(PREFIXO)) throw new IllegalArgumentException();
            int posicao = Integer.parseInt(texto.substring(PREFIXO.length()));
            if (posicao < 1 || posicao > MAXIMA) throw new IllegalArgumentException();
            return posicao;
        } catch (RuntimeException ex) { throw RegraNegocioException.invalido("Cursor inválido."); }
    }

    static String codificar(int posicao) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString((PREFIXO + posicao).getBytes(StandardCharsets.UTF_8));
    }
}
