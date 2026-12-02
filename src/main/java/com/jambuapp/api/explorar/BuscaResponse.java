package com.jambuapp.api.explorar;

import java.util.List;
import com.jambuapp.api.meal.MealResponse;
import com.jambuapp.api.restaurante.RestauranteResumido;

/** Busca do Explorar: até 20 por grupo, do melhor rank para o pior (a regra de `matchRank` do app). */
public record BuscaResponse(List<MealResponse> pratos, List<RestauranteResumido> restaurantes, List<PessoaSugerida> pessoas) {}
