package com.jambuapp.api.restaurante.places;

import org.jspecify.annotations.Nullable;

/**
 * Sugestão do autocomplete do Google, só para exibir (nada é guardado). {@code descricao} é o texto inteiro;
 * {@code nome} e {@code endereco} vêm do structuredFormat (mainText e secondaryText), como numa busca do Uber.
 */
public record SugestaoLugar(String googlePlaceId, String descricao, String nome, @Nullable String endereco) {}
