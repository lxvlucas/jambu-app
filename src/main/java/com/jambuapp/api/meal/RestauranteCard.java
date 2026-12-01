package com.jambuapp.api.meal;

import org.jspecify.annotations.Nullable;
import java.time.*;
import java.util.*;
import com.jambuapp.api.restaurante.CategoriaRestaurante;
import com.jambuapp.api.restaurante.Restaurante;

/** Restaurante do catálogo do Jambu (nunca dados do Google); bairro e categoria podem faltar em cadastros antigos. */
public record RestauranteCard(UUID id, @Nullable String nome, @Nullable String bairro, @Nullable CategoriaRestaurante categoria) {
    static RestauranteCard de(Restaurante r) {
        return new RestauranteCard(r.getId(), r.getNome(), r.getBairro(), r.getCategoria());
    }
}
