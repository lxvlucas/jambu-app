package com.jambuapp.api.restaurante;

import java.math.BigDecimal;
import com.jambuapp.api.foto.FotoPublicaResponse;
import org.jspecify.annotations.Nullable;

/**
 * Restaurante como aparece numa linha (salvos, listas): dados do catálogo, capa (foto aprovada do 1º prato do post
 * ativo mais recente ali), nota média das meals (decisão 5) e quantas avaliações tem.
 */
public record RestauranteResumido(RestauranteResumo restaurante, @Nullable FotoPublicaResponse capa,
        @Nullable BigDecimal notaMedia, long quantidadeAvaliacoes) {}
