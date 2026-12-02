package com.jambuapp.api.restaurante;

import java.math.BigDecimal;
import java.time.Instant;
import com.jambuapp.api.foto.FotoPublicaResponse;
import org.jspecify.annotations.Nullable;

/**
 * Restaurante nos meus salvos: dados do catálogo, capa (foto do 1º prato do post mais recente ali, se aprovada),
 * nota média das meals (decisão 5) e quantas avaliações tem.
 */
public record RestauranteSalvoResponse(RestauranteResumo restaurante, @Nullable FotoPublicaResponse capa,
        @Nullable BigDecimal notaMedia, long quantidadeAvaliacoes, Instant salvoEm) {}
