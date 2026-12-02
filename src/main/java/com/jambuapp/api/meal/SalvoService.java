package com.jambuapp.api.meal;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.*;
import com.jambuapp.api.comum.RegraNegocioException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Posts salvos (01/12): salvar e tirar são idempotentes; só posts ativos podem ser salvos. */
@Service
@Transactional
public class SalvoService {
    private final MealRepository meals;
    private final JdbcTemplate jdbc;
    private final Clock clock;
    public SalvoService(MealRepository meals, JdbcTemplate jdbc, Clock clock) {
        this.meals = meals; this.jdbc = jdbc; this.clock = clock;
    }
    public void salvar(UUID usuarioId, UUID mealId) {
        exigirAtiva(mealId);
        jdbc.update("insert into meals_salvas(usuario_id, meal_id, salva_em) values (?, ?, ?) on conflict do nothing",
                usuarioId, mealId, Timestamp.from(clock.instant()));
    }
    public void tirar(UUID usuarioId, UUID mealId) {
        exigirAtiva(mealId);
        jdbc.update("delete from meals_salvas where usuario_id = ? and meal_id = ?", usuarioId, mealId);
    }
    /** Quais destes posts a pessoa salvou, numa consulta só (card em lote). */
    @Transactional(readOnly = true)
    public Set<UUID> salvasPor(UUID usuarioId, Collection<UUID> mealIds) {
        if (mealIds.isEmpty()) return Set.of();
        return new HashSet<>(jdbc.queryForList("select meal_id from meals_salvas where usuario_id = ? and meal_id = any(?)",
                UUID.class, usuarioId, mealIds.toArray(UUID[]::new)));
    }
    private void exigirAtiva(UUID mealId) {
        if (meals.findByIdAndExcluidaEmIsNull(mealId).isEmpty()) throw RegraNegocioException.inexistente();
    }
}
