package com.jambuapp.api.meal;

import jakarta.validation.constraints.NotNull;

/** Pedido: start/end validados no servidor (não por anotação) para a mensagem dizer o motivo. */
public record MarcaReviewRequest(@NotNull TipoMarcaReview type, @NotNull Integer start, @NotNull Integer end, String url, Integer dishIndex) {}
