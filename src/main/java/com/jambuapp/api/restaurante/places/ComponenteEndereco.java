package com.jambuapp.api.restaurante.places;

import java.util.List;

/** Pedaço do endereço devolvido pelo Geocoding (addressComponents): texto longo, curto e tipos do Google. */
public record ComponenteEndereco(String longo, String curto, List<String> tipos) {
    public ComponenteEndereco {
        tipos = tipos == null ? List.of() : List.copyOf(tipos);
    }
}
