package com.jambuapp.api.meal;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;

public interface MealRepository extends JpaRepository<Meal, UUID> {
    @EntityGraph(attributePaths = {"autor", "restaurante", "dishes"})
    Optional<Meal> findByIdAndExcluidaEmIsNull(UUID id);
    long countByAutorIdAndExcluidaEmIsNull(UUID autorId);

    // Paginação apenas de IDs: nunca limitar um fetch join da coleção de Dishes.
    @Query(value = """
            select m.id from meals m
            where m.excluida_em is null
              and (cast(:autor as uuid) is null or m.autor_id = :autor)
              and (cast(:restaurante as uuid) is null or m.restaurante_id = :restaurante)
              and (cast(:instante as timestamptz) is null or (m.publicada_em, m.id) < (:instante, :ultimoId))
            order by m.publicada_em desc, m.id desc
            """, nativeQuery = true)
    List<UUID> buscarIds(UUID autor, UUID restaurante, Instant instante, UUID ultimoId, Pageable pagina);

    // Restaurante, "Mais antigas": do mais velho para o mais novo, cursor (publicada_em, id) crescente.
    @Query(value = """
            select m.id from meals m
            where m.excluida_em is null and m.restaurante_id = :restaurante
              and (cast(:instante as timestamptz) is null or (m.publicada_em, m.id) > (:instante, :ultimoId))
            order by m.publicada_em, m.id
            """, nativeQuery = true)
    List<UUID> buscarIdsAntigos(UUID restaurante, Instant instante, UUID ultimoId, Pageable pagina);

    // Restaurante, "Mais curtidas" (empate: a mais recente). A contagem muda entre páginas: posição numérica.
    @Query(value = """
            select m.id from meals m
            where m.excluida_em is null and m.restaurante_id = :restaurante
            order by (select count(*) from curtidas c where c.meal_id = m.id) desc, m.publicada_em desc, m.id desc
            limit :limite offset :posicao
            """, nativeQuery = true)
    List<UUID> buscarIdsMaisCurtidos(UUID restaurante, int posicao, int limite);

    // Feed (T19): "Para você" traz todos, inclusive os próprios posts (decisão 3 de 01/12, revê a RN-32);
    // na aba SEGUINDO, só de quem a pessoa segue (ninguém segue a si mesmo).
    @Query(value = """
            select m.id from meals m
            where m.excluida_em is null
              and (not :seguindo or exists
                  (select 1 from seguimentos s where s.seguidor_id = :usuario and s.seguido_id = m.autor_id))
              and (cast(:instante as timestamptz) is null or (m.publicada_em, m.id) < (:instante, :ultimoId))
            order by m.publicada_em desc, m.id desc
            """, nativeQuery = true)
    List<UUID> buscarIdsFeed(UUID usuario, boolean seguindo, Instant instante, UUID ultimoId, Pageable pagina);

    // Meus salvos (01/12): ordem de quando salvei, cursor (salva_em, meal_id); post excluído some.
    @Query(value = """
            select s.meal_id as "mealId", s.salva_em as "salvaEm" from meals_salvas s join meals m on m.id = s.meal_id
            where s.usuario_id = :usuario and m.excluida_em is null
              and (cast(:instante as timestamptz) is null or (s.salva_em, s.meal_id) < (:instante, :ultimoId))
            order by s.salva_em desc, s.meal_id desc
            """, nativeQuery = true)
    List<Salva> buscarSalvas(UUID usuario, Instant instante, UUID ultimoId, Pageable pagina);

    interface Salva {
        UUID getMealId();
        Instant getSalvaEm();
    }

    @EntityGraph(attributePaths = {"autor", "restaurante", "dishes"})
    @Query("select m from Meal m where m.id in :ids and m.excluidaEm is null")
    List<Meal> buscarCompletas(Collection<UUID> ids);

    @Query(value = """
            select medias.restaurante_id as "restauranteId", avg(medias.nota) as "notaMedia", count(*) as "quantidade",
                   sum(medias.pratos) as "quantidadePratos", max(medias.publicada_em) as "ultimaAvaliacaoEm"
            from (select m.id, m.restaurante_id, m.publicada_em, avg(d.nota) as nota, count(d.id) as pratos
                  from meals m join dishes d on d.meal_id = m.id
                  where m.excluida_em is null and m.restaurante_id in (:ids)
                  group by m.id, m.restaurante_id, m.publicada_em) medias
            group by medias.restaurante_id
            """, nativeQuery = true)
    List<EstatisticaRestaurante> estatisticas(Collection<UUID> ids);

    interface EstatisticaRestaurante {
        UUID getRestauranteId();
        BigDecimal getNotaMedia();
        long getQuantidade();
        long getQuantidadePratos();
        Instant getUltimaAvaliacaoEm();
    }
}
