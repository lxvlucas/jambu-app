package com.jambuapp.api.explorar;

import java.util.List;
import com.jambuapp.api.meal.MealResponse;
import com.jambuapp.api.restaurante.RestauranteResumido;
import org.jspecify.annotations.Nullable;

/**
 * Explorar (01/12). `regiao`: "Bairro e arredores" quando a resposta é da região de quem lê; null quando é o geral
 * (sem localização e sem posts, ou sem nada em alta na região).
 */
public record ExplorarResponse(@Nullable String regiao, List<MealResponse> emAlta,
        List<RestauranteResumido> restaurantesEmAlta, List<PessoaSugerida> pessoasParaSeguir) {}
