package com.jambuapp.api.restaurante.places;

import org.jspecify.annotations.Nullable;

/** Sugestão de endereço do Google para mover o mapa do "Onde fica?". Só exibida; nunca guardada. */
public record SugestaoEndereco(String googlePlaceId, String principal, @Nullable String secundario) {}
