package com.jambuapp.api.restaurante.places;

/** Endereço curto de um ponto, só para exibir (nunca guardar). Null quando o provedor não tem rua nem bairro. */
public interface GeocodificadorReverso {
    String endereco(double latitude, double longitude);
}
