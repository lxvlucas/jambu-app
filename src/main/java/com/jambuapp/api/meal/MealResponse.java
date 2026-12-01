package com.jambuapp.api.meal;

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
 * fotos (T16): só as aprovadas, na ordem do post (a 1ª é a capa); lista vazia quando nenhuma está aprovada.
 * curtidaPorMim e seguindoAutor dependem de quem lê (seguindoAutor é false no próprio post).
 */
public record MealResponse(UUID id, AutorCard autor, RestauranteCard restaurante,
        List<DishResponse> dishes, List<FotoPublicaResponse> fotos, BigDecimal notaOverall, String review,
        Boolean comeriaNovamente, Modalidade modalidade, LocalDate dataRefeicao, Instant publicadaEm, Instant editadaEm,
        long versao, long curtidas, long comentarios, boolean curtidaPorMim, boolean seguindoAutor) {
    static MealResponse de(Meal meal, FotoPublicaResponse avatar, List<FotoPublicaResponse> fotos, long curtidas,
            long comentarios, boolean curtidaPorMim, boolean seguindoAutor) {
        return new MealResponse(meal.getId(), AutorCard.de(meal.getAutor(), avatar),
                RestauranteCard.de(meal.getRestaurante()), meal.getDishes().stream()
                .map(d -> new DishResponse(d.getId(), d.getNome(), d.getNota(), d.getComeriaNovamente(), d.getPreco())).toList(),
                List.copyOf(fotos), meal.getNotaOverall(), meal.getReview(), meal.getComeriaNovamente(), meal.getModalidade(),
                meal.getDataRefeicao(), meal.getPublicadaEm(), meal.getEditadaEm(), meal.getVersao(),
                curtidas, comentarios, curtidaPorMim, seguindoAutor);
    }
    /** preco nulo quando não informado (T15). */
    public record DishResponse(UUID id, String nome, BigDecimal nota, Boolean comeriaNovamente, BigDecimal preco) {}
    /** avatar: foto de perfil aprovada, ou null (pendente/reprovada nunca aparece). */
    public record AutorCard(UUID id, String username, String nome, FotoPublicaResponse avatar) {
        static AutorCard de(Usuario u, FotoPublicaResponse avatar) {
            return new AutorCard(u.getId(), u.getUsername(), u.getNome(), avatar);
        }
    }
    /** Restaurante do catálogo do Jambu (nunca dados do Google); bairro e categoria podem faltar em cadastros antigos. */
    public record RestauranteCard(UUID id, String nome, String bairro, CategoriaRestaurante categoria) {
        static RestauranteCard de(Restaurante r) {
            return new RestauranteCard(r.getId(), r.getNome(), r.getBairro(), r.getCategoria());
        }
    }
}
