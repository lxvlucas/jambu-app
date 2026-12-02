package com.jambuapp.api.restaurante;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import com.jambuapp.api.comum.Paginacao;
import com.jambuapp.api.comum.RegraNegocioException;
import com.jambuapp.api.meal.CursorMeal;
import com.jambuapp.api.meal.PaginaCursor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Restaurantes salvos (01/12): salvar e tirar são idempotentes; a lista vem com capa, nota e contagem, em lote. */
@Service
@Transactional
public class RestauranteSalvoService {
    private final RestauranteRepository restaurantes;
    private final ResumoRestaurantes resumos;
    private final JdbcTemplate jdbc;
    private final Clock clock;
    public RestauranteSalvoService(RestauranteRepository restaurantes, ResumoRestaurantes resumos, JdbcTemplate jdbc, Clock clock) {
        this.restaurantes = restaurantes; this.resumos = resumos; this.jdbc = jdbc; this.clock = clock;
    }
    public void salvar(UUID usuarioId, UUID restauranteId) {
        exigirExistente(restauranteId);
        jdbc.update("insert into restaurantes_salvos(usuario_id, restaurante_id, salvo_em) values (?, ?, ?) on conflict do nothing",
                usuarioId, restauranteId, Timestamp.from(clock.instant()));
    }
    public void tirar(UUID usuarioId, UUID restauranteId) {
        exigirExistente(restauranteId);
        jdbc.update("delete from restaurantes_salvos where usuario_id = ? and restaurante_id = ?", usuarioId, restauranteId);
    }
    @Transactional(readOnly = true)
    public boolean salvoPor(UUID usuarioId, UUID restauranteId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists(select 1 from restaurantes_salvos where usuario_id = ? and restaurante_id = ?)",
                Boolean.class, usuarioId, restauranteId));
    }

    private record Ref(UUID id, Instant salvoEm) {}

    /** Meus restaurantes salvos, do mais recente para o mais antigo (cursor = quando salvei). */
    @Transactional(readOnly = true)
    public PaginaCursor<RestauranteSalvoResponse> listar(UUID usuarioId, String cursor, int limite) {
        Paginacao.limite(limite);
        var posicao = CursorMeal.ler(cursor);
        var refs = jdbc.query("""
                select restaurante_id, salvo_em from restaurantes_salvos
                where usuario_id = ? and (cast(? as timestamptz) is null or (salvo_em, restaurante_id) < (?, ?))
                order by salvo_em desc, restaurante_id desc limit ?
                """, (rs, i) -> new Ref(rs.getObject(1, UUID.class), rs.getTimestamp(2).toInstant()),
                usuarioId, ts(posicao.instante()), ts(posicao.instante()), posicao.id(), limite + 1);
        if (refs.isEmpty()) return new PaginaCursor<>(List.of(), null);
        boolean mais = refs.size() > limite;
        var selecionados = refs.subList(0, Math.min(limite, refs.size()));
        var porId = resumos.montar(selecionados.stream().map(Ref::id).toList()).stream()
                .collect(Collectors.toMap(r -> r.restaurante().id(), Function.identity()));
        var itens = selecionados.stream().filter(ref -> porId.containsKey(ref.id())).map(ref -> {
            var r = porId.get(ref.id());
            return new RestauranteSalvoResponse(r.restaurante(), r.capa(), r.notaMedia(), r.quantidadeAvaliacoes(), ref.salvoEm());
        }).toList();
        var ultimo = selecionados.getLast();
        return new PaginaCursor<>(itens, mais ? new CursorMeal(ultimo.salvoEm(), ultimo.id()).codificar() : null);
    }

    private void exigirExistente(UUID restauranteId) {
        if (!restaurantes.existsById(restauranteId)) throw RegraNegocioException.inexistente();
    }
    private static Timestamp ts(Instant instante) { return instante == null ? null : Timestamp.from(instante); }
}
