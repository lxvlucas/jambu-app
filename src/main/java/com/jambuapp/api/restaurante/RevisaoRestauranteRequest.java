package com.jambuapp.api.restaurante;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

public record RevisaoRestauranteRequest(@NotNull @PositiveOrZero Long versao,
        @NotNull SituacaoRestaurante situacao, @NotBlank @Size(max = 1000) String motivo,
        @Valid CorrecaoRestauranteRequest correcao) {
}
