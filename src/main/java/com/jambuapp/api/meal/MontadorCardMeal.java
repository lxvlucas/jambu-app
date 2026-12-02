package com.jambuapp.api.meal;

import java.util.*;
import com.jambuapp.api.foto.FotoTransacionalService;
import com.jambuapp.api.seguimento.SeguimentoService;
import org.springframework.stereotype.Component;

/**
 * Monta o card único de Meal ({@link MealResponse}) para quem lê. Tudo em lote: o número de consultas não cresce
 * com o tamanho da página (sem N+1). Roda dentro da transação de quem chama.
 */
@Component
class MontadorCardMeal {
    private static final ResumoCurtidas SEM_CURTIDAS = new ResumoCurtidas(0, false);
    private final FotoTransacionalService fotos;
    private final CurtidaService curtidas;
    private final ComentarioService comentarios;
    private final SeguimentoService seguimentos;
    private final SalvoService salvos;
    MontadorCardMeal(FotoTransacionalService fotos, CurtidaService curtidas, ComentarioService comentarios,
            SeguimentoService seguimentos, SalvoService salvos) {
        this.fotos = fotos;
        this.curtidas = curtidas;
        this.comentarios = comentarios;
        this.seguimentos = seguimentos;
        this.salvos = salvos;
    }
    /** Cards na mesma ordem das Meals recebidas (já carregadas com autor, restaurante e dishes). */
    List<MealResponse> montar(UUID leitor, List<Meal> meals) {
        Objects.requireNonNull(leitor, "leitor");
        if (meals.isEmpty()) return List.of();
        var ids = meals.stream().map(Meal::getId).toList();
        var autores = meals.stream().map(m -> m.getAutor().getId()).collect(java.util.stream.Collectors.toSet());
        var avatares = fotos.avataresAprovados(autores);
        var seguidos = seguimentos.seguidosEntre(leitor, autores);
        var fotosDosPratos = fotos.aprovadasPorId(meals.stream().flatMap(m -> m.getDishes().stream())
                .map(Dish::getFotoId).filter(Objects::nonNull).toList());
        var curtidasPorMeal = curtidas.resumos(leitor, ids);
        var comentariosPorMeal = comentarios.totais(ids);
        var salvas = salvos.salvasPor(leitor, ids);
        return meals.stream().map(m -> {
            var c = curtidasPorMeal.getOrDefault(m.getId(), SEM_CURTIDAS);
            var autor = m.getAutor().getId();
            return MealResponse.de(m, avatares.get(autor), fotosDosPratos, c.quantidade(),
                    comentariosPorMeal.getOrDefault(m.getId(), 0L), c.curtidaPorMim(), salvas.contains(m.getId()), seguidos.contains(autor));
        }).toList();
    }
}
