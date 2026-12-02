package com.jambuapp.api.lista;

import java.util.List;
import java.util.UUID;
import com.jambuapp.api.meal.MealResponse;
import com.jambuapp.api.restaurante.RestauranteResumido;
import com.jambuapp.api.usuario.UsuarioResumoResponse;

/**
 * Lista para quem lê: posts (card único, na ordem da lista; excluído some) e restaurantes (com capa, nota e
 * contagem). `minha`: quem lê é o dono; `salvaPorMim`: quem lê salvou a lista.
 */
public record ListaResponse(UUID id, String titulo, String descricao, UsuarioResumoResponse dono, boolean minha,
        boolean salvaPorMim, List<MealResponse> meals, List<RestauranteResumido> restaurantes) {}
