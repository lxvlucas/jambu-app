package com.jambuapp.api.meal;

import org.jspecify.annotations.Nullable;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import com.jambuapp.api.foto.FotoPublicaResponse;
import com.jambuapp.api.restaurante.CategoriaRestaurante;
import com.jambuapp.api.restaurante.Restaurante;
import com.jambuapp.api.usuario.Usuario;

/**
 * Card único de Meal: o mesmo formato no feed, em GET /meals/{id}, no perfil, no restaurante e na resposta de
 * publicar/editar. Montado só pelo {@link MontadorCardMeal}, em lote.
 * Foto por prato (V21): cada dish traz a sua foto aprovada, ou null; a capa do post é a foto do 1º prato.
 * curtidaPorMim, salvaPorMim e seguindoAutor dependem de quem lê (seguindoAutor é false no próprio post).
 */
public record MealResponse(UUID id, AutorCard autor, RestauranteCard restaurante,
        List<DishResponse> dishes, BigDecimal notaOverall, @Nullable String review, List<MarcaReviewResponse> reviewMarks,
        @Nullable UUID choiceDishId, @Nullable Modalidade modalidade, LocalDate dataRefeicao, Instant publicadaEm, @Nullable Instant editadaEm,
        long versao, long curtidas, long comentarios, boolean curtidaPorMim, boolean salvaPorMim, boolean seguindoAutor) {
    static MealResponse de(Meal meal, FotoPublicaResponse avatar, Map<UUID, FotoPublicaResponse> fotosAprovadas, long curtidas,
            long comentarios, boolean curtidaPorMim, boolean salvaPorMim, boolean seguindoAutor) {
        return new MealResponse(meal.getId(), AutorCard.de(meal.getAutor(), avatar),
                RestauranteCard.de(meal.getRestaurante()), meal.getDishes().stream()
                .map(d -> new DishResponse(d.getId(), d.getNome(), d.getNota(), d.getPreco(),
                        d.getFotoId() == null ? null : fotosAprovadas.get(d.getFotoId()))).toList(),
                meal.getNotaOverall(), meal.getReview(),
                meal.getMarcas().stream().map(m -> m.resposta(meal.getDishes())).toList(),
                meal.getChoice() == null ? null : meal.getChoice().getId(), meal.getModalidade(),
                meal.getDataRefeicao(), meal.getPublicadaEm(), meal.getEditadaEm(), meal.getVersao(),
                curtidas, comentarios, curtidaPorMim, salvaPorMim, seguindoAutor);
    }
}
