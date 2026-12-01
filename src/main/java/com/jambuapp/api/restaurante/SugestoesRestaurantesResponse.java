package com.jambuapp.api.restaurante;

import org.jspecify.annotations.Nullable;
import java.util.*;
import com.jambuapp.api.restaurante.places.SugestaoLugar;

public record SugestoesRestaurantesResponse(List<RestauranteResumo> locais, List<SugestaoLugar> itens,
        String estadoExterno, boolean podeVerMais, boolean podeAdicionar, @Nullable UUID tokenSessao,
        @Nullable String atribuicaoGoogleMaps) {}
