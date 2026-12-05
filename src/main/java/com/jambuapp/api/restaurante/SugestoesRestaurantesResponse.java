package com.jambuapp.api.restaurante;

import org.jspecify.annotations.Nullable;
import java.util.*;
import com.jambuapp.api.restaurante.places.SugestaoLugar;

/**
 * Busca de restaurantes. {@code resultados} é a lista única da E3 (Jambu primeiro, depois Google). {@code locais},
 * {@code itens} e {@code podeVerMais} ficam até a E4 para o app antigo, que mostra as duas listas separadas.
 */
public record SugestoesRestaurantesResponse(List<ResultadoBusca> resultados, List<RestauranteResumo> locais,
        List<SugestaoLugar> itens, String estadoExterno, boolean podeVerMais, boolean podeAdicionar,
        @Nullable UUID tokenSessao, @Nullable String atribuicaoGoogleMaps) {}
