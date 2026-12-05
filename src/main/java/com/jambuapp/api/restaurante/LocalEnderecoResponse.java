package com.jambuapp.api.restaurante;

import org.jspecify.annotations.Nullable;

/**
 * Ponto do endereço escolhido, só para mover a câmera do mapa (nunca guardado: o ponto salvo é o que a pessoa confirma).
 * estado: DISPONIVEL, FORA_DA_AREA, AGUARDE, LIMITE_DIARIO, COTA_ESGOTADA, DESATIVADO ou INDISPONIVEL.
 */
public record LocalEnderecoResponse(@Nullable Double latitude, @Nullable Double longitude, String estado) {}
