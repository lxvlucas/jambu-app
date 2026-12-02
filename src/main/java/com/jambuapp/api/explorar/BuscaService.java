package com.jambuapp.api.explorar;

import java.util.List;
import java.util.UUID;
import com.jambuapp.api.comum.Paginacao;
import com.jambuapp.api.comum.RegraNegocioException;
import com.jambuapp.api.foto.FotoTransacionalService;
import com.jambuapp.api.meal.ConsultaMealService;
import com.jambuapp.api.restaurante.NomesRestaurantes;
import com.jambuapp.api.restaurante.ResumoRestaurantes;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Busca no servidor (01/12), com a regra de `matchRank` do app (src/domain/explore.ts): texto e termo sem acento e
 * sem maiúsculas; rank 0 começa com o termo, 1 alguma palavra começa, 2 aparece no meio. O termo normalizado só tem
 * letras, números e espaço, então não carrega `%` nem `_` para o LIKE.
 */
@Service
@Transactional(readOnly = true)
public class BuscaService {
    static final int LIMITE = 20;
    static final int TERMO_MINIMO = 2;

    private final JdbcTemplate jdbc;
    private final ConsultaMealService consultas;
    private final ResumoRestaurantes resumos;
    private final FotoTransacionalService fotos;

    public BuscaService(JdbcTemplate jdbc, ConsultaMealService consultas, ResumoRestaurantes resumos,
            FotoTransacionalService fotos) {
        this.jdbc = jdbc; this.consultas = consultas; this.resumos = resumos; this.fotos = fotos;
    }

    public BuscaResponse buscar(UUID leitor, String q) {
        String termo = NomesRestaurantes.normalizar(Paginacao.termo(q).replaceFirst("^@", ""));
        if (termo.length() < TERMO_MINIMO)
            throw RegraNegocioException.invalido("Digite pelo menos " + TERMO_MINIMO + " letras ou números para buscar.");
        return new BuscaResponse(consultas.cardsDe(leitor, pratos(termo)), resumos.montar(restaurantes(termo)),
                pessoas(termo));
    }

    /** CASE do rank sobre a expressão de texto já normalizada; usa o termo 3 vezes. */
    private static String rank(String texto) {
        return "(case when %1$s like ? || '%%' then 0 when ' ' || %1$s like '%% ' || ? || '%%' then 1 when %1$s like '%%' || ? || '%%' then 2 end)"
                .formatted(texto);
    }

    private List<UUID> pratos(String termo) {
        return jdbc.queryForList("""
                select m.id from (
                    select d.meal_id, min(%s) as rank from dishes d
                    where jambu_normalizar(d.nome) like '%%' || ? || '%%' group by d.meal_id) x
                join meals m on m.id = x.meal_id
                where m.excluida_em is null
                order by x.rank, m.publicada_em desc, m.id desc
                limit ?
                """.formatted(rank("jambu_normalizar(d.nome)")), UUID.class, termo, termo, termo, termo, LIMITE);
    }

    private List<UUID> restaurantes(String termo) {
        return jdbc.queryForList("""
                select r.id from restaurantes r
                where r.situacao <> 'REJEITADO' and r.nome_normalizado like '%%' || ? || '%%'
                order by %s, r.nome, r.id
                limit ?
                """.formatted(rank("r.nome_normalizado")), UUID.class, termo, termo, termo, termo, LIMITE);
    }

    private List<PessoaSugerida> pessoas(String termo) {
        record Linha(UUID id, String username, String nome, long meals) {}
        var linhas = jdbc.query("""
                select u.id, u.username, u.nome,
                       (select count(*) from meals m where m.autor_id = u.id and m.excluida_em is null) as meals
                from usuarios u
                where jambu_normalizar(u.username) like '%%' || ? || '%%' or jambu_normalizar(coalesce(u.nome, '')) like '%%' || ? || '%%'
                order by least(%s, %s), coalesce(u.nome, u.username), u.id
                limit ?
                """.formatted(rank("jambu_normalizar(u.username)"), rank("jambu_normalizar(coalesce(u.nome, ''))")),
                (rs, i) -> new Linha(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getLong(4)),
                termo, termo, termo, termo, termo, termo, termo, termo, LIMITE);
        var avatares = fotos.avataresAprovados(linhas.stream().map(Linha::id).toList());
        return linhas.stream()
                .map(l -> new PessoaSugerida(l.id(), l.username(), l.nome(), avatares.get(l.id()), l.meals())).toList();
    }
}
