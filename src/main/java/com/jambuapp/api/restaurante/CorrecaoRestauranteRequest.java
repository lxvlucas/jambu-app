package com.jambuapp.api.restaurante;

import jakarta.validation.constraints.*;

public record CorrecaoRestauranteRequest(@NotBlank @Size(max = 150) String nome, @NotNull Double latitude,
        @NotNull Double longitude, @NotNull CategoriaRestaurante categoria) {}
