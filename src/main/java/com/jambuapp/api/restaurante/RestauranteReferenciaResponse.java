package com.jambuapp.api.restaurante;

import java.util.UUID;

public record RestauranteReferenciaResponse(UUID id, String googlePlaceId) {
    public static RestauranteReferenciaResponse de(Restaurante restaurante) {
        return new RestauranteReferenciaResponse(restaurante.getId(), restaurante.getGooglePlaceId());
    }
}
