package com.jambuapp.api.meal;

import java.time.LocalDate;
import java.util.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

/**
 * Foto por prato (V21): cada DishRequest traz o seu fotoId; a capa do post é a foto do 1º prato.
 * Choice e marcas "dish" apontam para o prato pela posição em dishes (o prato novo ainda não tem id); a resposta
 * devolve o id. modalidade e dataRefeicao são opcionais (data ausente = hoje em São Luís).
 */
public record MealRequest(@NotNull UUID restauranteId,
        @NotEmpty @Size(max = 50) List<@NotNull @Valid DishRequest> dishes,
        @Size(max = 10000) String review,
        @Size(max = 500) List<@NotNull @Valid MarcaReviewRequest> reviewMarks,
        Integer choiceDishIndex,
        Modalidade modalidade, LocalDate dataRefeicao, @PositiveOrZero Long versao) {
    /** Sem marcas nem Choice (o caso comum nos testes e scripts). */
    public MealRequest(UUID restauranteId, List<DishRequest> dishes, String review, Modalidade modalidade,
            LocalDate dataRefeicao, Long versao) {
        this(restauranteId, dishes, review, null, null, modalidade, dataRefeicao, versao);
    }
}
