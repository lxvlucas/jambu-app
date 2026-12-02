package com.jambuapp.api.restaurante;

import java.math.RoundingMode;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import com.jambuapp.api.foto.FotoPublicaResponse;
import com.jambuapp.api.foto.FotoTransacionalService;
import com.jambuapp.api.meal.MealRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Monta {@link RestauranteResumido} em lote (4 consultas, qualquer quantidade): usado por salvos e listas. */
@Component
public class ResumoRestaurantes {
    private final RestauranteRepository restaurantes;
    private final MealRepository meals;
    private final FotoTransacionalService fotos;
    private final JdbcTemplate jdbc;
    public ResumoRestaurantes(RestauranteRepository restaurantes, MealRepository meals, FotoTransacionalService fotos,
            JdbcTemplate jdbc) {
        this.restaurantes = restaurantes; this.meals = meals; this.fotos = fotos; this.jdbc = jdbc;
    }

    /** Resumos na mesma ordem dos ids; id inexistente fica de fora. */
    @Transactional(readOnly = true)
    public List<RestauranteResumido> montar(List<UUID> ids) {
        if (ids.isEmpty()) return List.of();
        var porId = restaurantes.findAllById(ids).stream().collect(Collectors.toMap(Restaurante::getId, Function.identity()));
        var estatisticas = meals.estatisticas(ids).stream()
                .collect(Collectors.toMap(MealRepository.EstatisticaRestaurante::getRestauranteId, Function.identity()));
        var capas = capas(ids);
        return ids.stream().filter(porId::containsKey).map(id -> {
            var estatistica = estatisticas.get(id);
            return new RestauranteResumido(RestauranteResumo.de(porId.get(id)), capas.get(id),
                    estatistica == null ? null : estatistica.getNotaMedia().setScale(2, RoundingMode.HALF_UP),
                    estatistica == null ? 0 : estatistica.getQuantidade());
        }).toList();
    }

    /** Capa de cada restaurante: foto do 1º prato do post ativo mais recente, se aprovada. */
    private Map<UUID, FotoPublicaResponse> capas(List<UUID> restauranteIds) {
        Map<UUID, UUID> fotoPorRestaurante = new HashMap<>();
        jdbc.query("""
                select distinct on (m.restaurante_id) m.restaurante_id, d.foto_id
                from meals m join dishes d on d.meal_id = m.id and d.ordem = 0
                where m.excluida_em is null and d.foto_id is not null and m.restaurante_id = any(?)
                order by m.restaurante_id, m.publicada_em desc, m.id desc
                """, rs -> { fotoPorRestaurante.put(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)); },
                (Object) restauranteIds.toArray(UUID[]::new));
        var aprovadas = fotos.aprovadasPorId(fotoPorRestaurante.values());
        Map<UUID, FotoPublicaResponse> capas = new HashMap<>();
        fotoPorRestaurante.forEach((restaurante, foto) -> {
            var publica = aprovadas.get(foto);
            if (publica != null) capas.put(restaurante, publica);
        });
        return capas;
    }
}
