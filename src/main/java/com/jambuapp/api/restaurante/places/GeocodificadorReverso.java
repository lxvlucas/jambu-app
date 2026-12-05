package com.jambuapp.api.restaurante.places;

/** Endereço de um ponto em duas linhas, só para exibir (nunca guardar). Null quando o provedor não tem rua nem bairro. */
public interface GeocodificadorReverso {
    EnderecoCurto endereco(double latitude, double longitude);
}
