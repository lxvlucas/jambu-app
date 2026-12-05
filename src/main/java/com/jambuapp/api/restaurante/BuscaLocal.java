package com.jambuapp.api.restaurante;

import java.util.List;

/**
 * Resultado da busca no catálogo (E4). {@code fortes}: batem o que foi digitado; {@code fracas}: só parecidas (erro de
 * digitação), no máximo {@link #MAXIMO_FRACAS}. Quem mostra o quê decide a {@link ListaUnificada}.
 */
public record BuscaLocal(List<RestauranteResumo> fortes, List<RestauranteResumo> fracas) {
    public static final int MAXIMO_FRACAS = 5;
    public boolean vazia() { return fortes.isEmpty() && fracas.isEmpty(); }
}
