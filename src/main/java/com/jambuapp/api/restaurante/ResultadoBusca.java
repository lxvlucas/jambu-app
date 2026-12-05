package com.jambuapp.api.restaurante;

import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * Uma linha da busca de restaurantes (E3), estilo Uber: {@code nome} em cima, {@code endereco} (rua, bairro) embaixo.
 * JAMBU traz o restaurante, a nota média e quantas avaliações tem; GOOGLE traz só o place_id para a seleção.
 */
public record ResultadoBusca(TipoResultadoBusca tipo, @Nullable String nome, @Nullable String endereco,
        @Nullable RestauranteResumo restaurante, @Nullable String googlePlaceId, @Nullable BigDecimal notaMedia,
        long quantidadeAvaliacoes) {}
