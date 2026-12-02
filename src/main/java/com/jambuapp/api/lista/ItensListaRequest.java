package com.jambuapp.api.lista;

import java.util.List;
import java.util.UUID;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/** Itens para pôr no fim da lista; os que já estão nela são ignorados. */
public record ItensListaRequest(@Nullable @Size(max = 100) List<@NotNull UUID> mealIds,
        @Nullable @Size(max = 100) List<@NotNull UUID> restauranteIds) {}
