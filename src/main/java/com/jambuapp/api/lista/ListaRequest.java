package com.jambuapp.api.lista;

import java.util.List;
import java.util.UUID;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/** Lista nova (Eatlist): título até 40 e descrição até 150, como o app valida; itens opcionais na criação. */
public record ListaRequest(@NotBlank @Size(max = 40) String titulo, @Nullable @Size(max = 150) String descricao,
        @Nullable @Size(max = 100) List<@NotNull UUID> mealIds, @Nullable @Size(max = 100) List<@NotNull UUID> restauranteIds) {}
