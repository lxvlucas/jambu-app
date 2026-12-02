package com.jambuapp.api.explorar;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.*;
import com.jambuapp.api.comum.RegraNegocioException;
import com.jambuapp.api.foto.FotoTransacionalService;
import com.jambuapp.api.meal.ConsultaMealService;
import com.jambuapp.api.restaurante.ResumoRestaurantes;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Explorar (01/12). "Em alta", como o `trending` do app: primeiro os posts dos últimos 7 dias, depois os mais antigos
 * para completar até 20; em cada grupo, por 2 × curtidas + comentários e desempate pelo mais novo. (Num post da
 * semana, contar tudo dá o mesmo que contar só a semana: ninguém curte antes de o post existir.) Região: raio de
 * 20 km em volta da localização do aparelho ou, sem ela, do centro dos restaurantes onde a pessoa já publicou. Sem
 * região, ou sem nenhum post nela, o geral.
 */
@Service
@Transactional(readOnly = true)
public class ExplorarService {
    static final double RAIO_METROS = 20_000;
    static final Duration JANELA = Duration.ofDays(7);
    static final int LIMITE_POSTS = 20;
    static final int LIMITE_RESTAURANTES = 10;
    static final int LIMITE_PESSOAS = 10;
    /** Distância plana corrigida pela latitude, como `jambu_bairro_do_ponto` (V15): basta para 20 km. */
    private static final String NA_REGIAO = """
            (not ? or (r.latitude is not null
              and 111320 * sqrt(power(r.latitude - ?, 2) + power((r.longitude - ?) * cos(radians(?)), 2)) <= ?))""";

    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final ConsultaMealService consultas;
    private final ResumoRestaurantes resumos;
    private final FotoTransacionalService fotos;

    public ExplorarService(JdbcTemplate jdbc, Clock clock, ConsultaMealService consultas, ResumoRestaurantes resumos,
            FotoTransacionalService fotos) {
        this.jdbc = jdbc; this.clock = clock; this.consultas = consultas; this.resumos = resumos; this.fotos = fotos;
    }

    private record Ponto(double lat, double lon) {}

    public ExplorarResponse explorar(UUID leitor, @Nullable Double lat, @Nullable Double lon) {
        Ponto centro = lat != null || lon != null ? validar(lat, lon) : centroDosMeusPosts(leitor);
        Timestamp semana = Timestamp.from(clock.instant().minus(JANELA));
        List<UUID> emAlta = centro == null ? List.of() : emAlta(centro, semana);
        if (emAlta.isEmpty()) {
            centro = null;
            emAlta = emAlta(null, semana);
        }
        var cards = consultas.cardsDe(leitor, emAlta);
        var restaurantes = cards.stream().map(c -> c.restaurante().id()).distinct().limit(LIMITE_RESTAURANTES).toList();
        return new ExplorarResponse(centro == null ? null : rotulo(centro), cards, resumos.montar(restaurantes),
                pessoas(leitor, centro));
    }

    private static Ponto validar(@Nullable Double lat, @Nullable Double lon) {
        if (lat == null || lon == null)
            throw RegraNegocioException.invalido("Envie lat e lon juntos, ou nenhum dos dois.");
        if (!Double.isFinite(lat) || !Double.isFinite(lon) || lat < -90 || lat > 90 || lon < -180 || lon > 180)
            throw RegraNegocioException.invalido("Localização inválida: lat entre -90 e 90, lon entre -180 e 180.");
        return new Ponto(lat, lon);
    }

    private @Nullable Ponto centroDosMeusPosts(UUID leitor) {
        return jdbc.query("""
                select avg(r.latitude), avg(r.longitude) from meals m join restaurantes r on r.id = m.restaurante_id
                where m.autor_id = ? and m.excluida_em is null and r.latitude is not null
                """, rs -> {
            rs.next();
            double latMedia = rs.getDouble(1);
            return rs.wasNull() ? null : new Ponto(latMedia, rs.getDouble(2));
        }, leitor);
    }

    private List<UUID> emAlta(@Nullable Ponto centro, Timestamp semana) {
        return jdbc.queryForList("""
                select m.id from meals m join restaurantes r on r.id = m.restaurante_id
                where m.excluida_em is null and %s
                order by (m.publicada_em >= ?) desc,
                         2 * (select count(*) from curtidas c where c.meal_id = m.id)
                         + (select count(*) from comentarios k where k.meal_id = m.id and k.excluido_em is null) desc,
                         m.publicada_em desc, m.id desc
                limit ?
                """.formatted(NA_REGIAO), UUID.class, parametros(List.of(), centro, List.of(semana, LIMITE_POSTS)));
    }

    private List<PessoaSugerida> pessoas(UUID leitor, @Nullable Ponto centro) {
        record Linha(UUID id, String username, String nome, long meals) {}
        var linhas = jdbc.query("""
                select u.id, u.username, u.nome, count(*) as meals
                from meals m join restaurantes r on r.id = m.restaurante_id join usuarios u on u.id = m.autor_id
                where m.excluida_em is null and m.autor_id <> ?
                  and not exists (select 1 from seguimentos s where s.seguidor_id = ? and s.seguido_id = m.autor_id)
                  and %s
                group by u.id, u.username, u.nome
                order by count(*) desc, max(m.publicada_em) desc, u.id
                limit ?
                """.formatted(NA_REGIAO), (rs, i) -> new Linha(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getLong(4)),
                parametros(List.of(leitor, leitor), centro, List.of(LIMITE_PESSOAS)));
        var avatares = fotos.avataresAprovados(linhas.stream().map(Linha::id).toList());
        return linhas.stream()
                .map(l -> new PessoaSugerida(l.id(), l.username(), l.nome(), avatares.get(l.id()), l.meals())).toList();
    }

    private @Nullable String rotulo(Ponto centro) {
        String bairro = jdbc.queryForObject("select jambu_bairro_do_ponto(?, ?)", String.class, centro.lat(), centro.lon());
        return bairro == null ? null : bairro + " e arredores";
    }

    /** Parâmetros na ordem do SQL: os de antes, os 5 do filtro de região, os de depois. */
    private static Object[] parametros(List<Object> antes, @Nullable Ponto centro, List<Object> depois) {
        List<Object> todos = new ArrayList<>(antes);
        todos.add(centro != null);
        todos.add(centro == null ? 0.0 : centro.lat());
        todos.add(centro == null ? 0.0 : centro.lon());
        todos.add(centro == null ? 0.0 : centro.lat());
        todos.add(RAIO_METROS);
        todos.addAll(depois);
        return todos.toArray();
    }
}
