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
    public PaginaCursor<MealResponse> listar(UUID leitor, UUID autor, UUID restaurante, String cursor, int limite) {
        return pagina(leitor, cursor, limite, (posicao, pagina) -> meals.buscarIds(autor, restaurante,
                posicao.instante(), posicao.id(), pagina));
    }
    /** Posts do restaurante nos filtros da tela; o cursor só vale na ordem em que foi gerado. */
    public PaginaCursor<MealResponse> doRestaurante(UUID leitor, UUID restaurante, OrdemMeals ordem, String cursor, int limite) {
        return switch (ordem) {
            case RECENTES -> listar(leitor, null, restaurante, cursor, limite);
            case ANTIGAS -> pagina(leitor, cursor, limite, (posicao, pagina) -> meals.buscarIdsAntigos(restaurante,
                    posicao.instante(), posicao.id(), pagina));
            case CURTIDAS -> maisCurtidos(leitor, restaurante, cursor, limite);
        };
    }
    private PaginaCursor<MealResponse> maisCurtidos(UUID leitor, UUID restaurante, String cursor, int limite) {
        Paginacao.limite(limite);
        int posicao = CursorPosicao.ler(cursor);
        var ids = meals.buscarIdsMaisCurtidos(restaurante, posicao, limite + 1);
        boolean mais = ids.size() > limite;
        var selecionados = ids.subList(0, Math.min(limite, ids.size()));
        return new PaginaCursor<>(cardsDe(leitor, selecionados), mais ? CursorPosicao.codificar(posicao + limite) : null);
    }
    /** Feed (T19): abas "Para você" e "Seguindo"; o restaurante vem do catálogo do Jambu, nunca do Google. */
    public PaginaCursor<MealResponse> feed(UUID usuario, AbaFeed aba, String cursor, int limite) {
        return pagina(usuario, cursor, limite, (posicao, pagina) -> meals.buscarIdsFeed(usuario, aba == AbaFeed.SEGUINDO,
                posicao.instante(), posicao.id(), pagina));
    }
    /** Cards destes posts, na ordem dada (para listas); post excluído ou inexistente fica de fora. */
    public List<MealResponse> cardsDe(UUID leitor, List<UUID> mealIds) {
        if (mealIds.isEmpty()) return List.of();
        var porId = meals.buscarCompletas(mealIds).stream().collect(Collectors.toMap(Meal::getId, Function.identity()));
        return cards.montar(leitor, mealIds.stream().filter(porId::containsKey).map(porId::get).toList());
    }
    /** Meus posts salvos, do salvo mais recente para o mais antigo (o cursor é a data em que salvei). */
    public PaginaCursor<MealResponse> salvas(UUID leitor, String cursor, int limite) {
        Paginacao.limite(limite);
        var posicao = CursorMeal.ler(cursor);
        var refs = meals.buscarSalvas(leitor, posicao.instante(), posicao.id(), PageRequest.of(0, limite + 1));
        if (refs.isEmpty()) return new PaginaCursor<>(List.of(), null);
        boolean mais = refs.size() > limite;
        var selecionadas = refs.subList(0, Math.min(limite, refs.size()));
        var porId = meals.buscarCompletas(selecionadas.stream().map(MealRepository.Salva::getMealId).toList()).stream()
                .collect(Collectors.toMap(Meal::getId, Function.identity()));
        var ordenadas = selecionadas.stream().map(s -> porId.get(s.getMealId())).toList();
        var ultima = selecionadas.getLast();
        return new PaginaCursor<>(cards.montar(leitor, ordenadas),
                mais ? new CursorMeal(ultima.getSalvaEm(), ultima.getMealId()).codificar() : null);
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
