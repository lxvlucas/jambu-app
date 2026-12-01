package com.jambuapp.api.meal;

import java.util.*;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;
import com.jambuapp.api.comum.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/** Leituras de Meal. Toda rota devolve o mesmo card ({@link MealResponse}), montado para quem lê. */
@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class ConsultaMealService {
    private final MealRepository meals;
    private final MontadorCardMeal cards;
    ConsultaMealService(MealRepository meals, MontadorCardMeal cards) {
        this.meals = meals;
        this.cards = cards;
    }
    public MealResponse consultar(UUID leitor, UUID id) {
        var meal = meals.findByIdAndExcluidaEmIsNull(id).orElseThrow(RegraNegocioException::inexistente);
        return cards.montar(leitor, List.of(meal)).getFirst();
    }
    public PaginaCursor<MealResponse> listar(UUID leitor, UUID autor, UUID restaurante, UUID timeline, String cursor, int limite) {
        return pagina(leitor, cursor, limite, (posicao, pagina) -> meals.buscarIds(autor, restaurante, timeline,
                posicao.instante(), posicao.id(), pagina));
    }
    /** Feed (T19): abas "Para você" e "Seguindo"; o restaurante vem do catálogo do Jambu, nunca do Google. */
    public PaginaCursor<MealResponse> feed(UUID usuario, AbaFeed aba, String cursor, int limite) {
        return pagina(usuario, cursor, limite, (posicao, pagina) -> meals.buscarIdsFeed(usuario, aba == AbaFeed.SEGUINDO,
                posicao.instante(), posicao.id(), pagina));
    }
    private PaginaCursor<MealResponse> pagina(UUID leitor, String cursor, int limite,
            BiFunction<CursorMeal, PageRequest, List<UUID>> buscar) {
        Paginacao.limite(limite);
        var ids = buscar.apply(CursorMeal.ler(cursor), PageRequest.of(0, limite + 1));
        if (ids.isEmpty()) return new PaginaCursor<>(List.of(), null);
        boolean mais = ids.size() > limite;
        var selecionados = ids.subList(0, Math.min(limite, ids.size()));
        var porId = meals.buscarCompletas(selecionados).stream().collect(Collectors.toMap(Meal::getId, Function.identity()));
        var ordenadas = selecionados.stream().map(porId::get).toList();
        var ultima = ordenadas.getLast();
        return new PaginaCursor<>(cards.montar(leitor, ordenadas),
                mais ? new CursorMeal(ultima.getPublicadaEm(), ultima.getId()).codificar() : null);
    }
}
