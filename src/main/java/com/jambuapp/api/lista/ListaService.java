package com.jambuapp.api.lista;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.*;
import com.jambuapp.api.comum.Hash;
import com.jambuapp.api.comum.PaginaResponse;
import com.jambuapp.api.comum.Paginacao;
import com.jambuapp.api.comum.RegraNegocioException;
import com.jambuapp.api.foto.FotoPublicaResponse;
import com.jambuapp.api.foto.FotoTransacionalService;
import com.jambuapp.api.meal.ConsultaMealService;
import com.jambuapp.api.restaurante.RestauranteResumido;
import com.jambuapp.api.restaurante.ResumoRestaurantes;
import com.jambuapp.api.usuario.UsuarioResumoResponse;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Listas da Eatlist (01/12). Públicas pelo id (como o post); só o dono adiciona itens (checagem de posse no servidor,
 * com a lista travada). Criar é idempotente por Idempotency-Key. Post excluído some da lista e das contagens.
 */
@Service
@Transactional
public class ListaService {
    static final int MAX_ITENS = 500;
    private static final int FOTOS_NA_CAPA = 4;
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final JsonMapper json;
    private final ConsultaMealService consultas;
    private final ResumoRestaurantes resumos;
    private final FotoTransacionalService fotos;
    public ListaService(JdbcTemplate jdbc, Clock clock, JsonMapper json, ConsultaMealService consultas,
            ResumoRestaurantes resumos, FotoTransacionalService fotos) {
        this.jdbc = jdbc; this.clock = clock; this.json = json; this.consultas = consultas; this.resumos = resumos; this.fotos = fotos;
    }

    private record Cabecalho(UUID dono, String titulo, String descricao, String username, String nome) {}
    private record Idempotencia(String hash, UUID listaId) {}

    public ListaResponse criar(UUID donoId, String chave, ListaRequest entrada) {
        if (chave == null || !chave.matches("[a-zA-Z0-9._:-]{1,128}"))
            throw RegraNegocioException.invalido("Informe Idempotency-Key com 1 a 128 caracteres alfanuméricos, ponto, _, : ou -.");
        var titulo = entrada.titulo().strip();
        var descricao = entrada.descricao() == null ? "" : entrada.descricao().strip();
        var mealIds = distintos(entrada.mealIds());
        var restauranteIds = distintos(entrada.restauranteIds());
        String hash = Hash.sha256(json.writeValueAsString(new ListaRequest(titulo, descricao, mealIds, restauranteIds)));
        var anterior = jdbc.query("select hash_requisicao, lista_id from listas_idempotentes where dono_id = ? and chave = ?",
                (rs, i) -> new Idempotencia(rs.getString(1), rs.getObject(2, UUID.class)), donoId, chave);
        if (!anterior.isEmpty()) {
            if (!anterior.getFirst().hash().equals(hash))
                throw RegraNegocioException.conflito("Chave de idempotência já usada com outro conteúdo.");
            return consultar(donoId, anterior.getFirst().listaId());
        }
        validarItens(mealIds, restauranteIds);
        UUID id = UUID.randomUUID();
        var agora = Timestamp.from(clock.instant());
        jdbc.update("insert into listas(id, dono_id, titulo, descricao, criada_em, atualizada_em) values (?, ?, ?, ?, ?, ?)",
                id, donoId, titulo, descricao, agora, agora);
        inserir(id, 0, mealIds, restauranteIds);
        jdbc.update("insert into listas_idempotentes(dono_id, chave, hash_requisicao, lista_id, criada_em) values (?, ?, ?, ?, ?)",
                donoId, chave, hash, id, agora);
        return consultar(donoId, id);
    }

    @Transactional(readOnly = true)
    public ListaResponse consultar(UUID leitor, UUID id) {
        var lista = jdbc.query("""
                select l.dono_id, l.titulo, l.descricao, u.username, u.nome from listas l join usuarios u on u.id = l.dono_id
                where l.id = ?""", (rs, i) -> new Cabecalho(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                rs.getString(4), rs.getString(5)), id).stream().findFirst().orElseThrow(RegraNegocioException::inexistente);
        List<UUID> mealIds = new ArrayList<>();
        List<UUID> restauranteIds = new ArrayList<>();
        jdbc.query("select meal_id, restaurante_id from lista_itens where lista_id = ? order by ordem", rs -> {
            UUID meal = rs.getObject(1, UUID.class);
            if (meal != null) mealIds.add(meal);
            else restauranteIds.add(rs.getObject(2, UUID.class));
        }, id);
        boolean salva = Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists(select 1 from listas_salvas where usuario_id = ? and lista_id = ?)", Boolean.class, leitor, id));
        return new ListaResponse(id, lista.titulo(), lista.descricao(),
                new UsuarioResumoResponse(lista.dono(), lista.username(), lista.nome()), lista.dono().equals(leitor), salva,
                fotos.capasDeListas(List.of(id)).get(id), consultas.cardsDe(leitor, mealIds), resumos.montar(restauranteIds));
    }

    /** Põe os itens no fim; os que já estão na lista são ignorados. Só o dono (403 para outra pessoa). */
    public ListaResponse adicionar(UUID usuarioId, UUID id, ItensListaRequest entrada) {
        var dono = jdbc.query("select dono_id from listas where id = ? for update", (rs, i) -> rs.getObject(1, UUID.class), id)
                .stream().findFirst().orElseThrow(RegraNegocioException::inexistente);
        if (!dono.equals(usuarioId)) throw RegraNegocioException.proibido();
        var mealIds = distintos(entrada.mealIds());
        var restauranteIds = distintos(entrada.restauranteIds());
        validarItens(mealIds, restauranteIds);
        Set<UUID> presentes = new HashSet<>(jdbc.queryForList(
                "select coalesce(meal_id, restaurante_id) from lista_itens where lista_id = ?", UUID.class, id));
        var novasMeals = mealIds.stream().filter(m -> !presentes.contains(m)).toList();
        var novosRestaurantes = restauranteIds.stream().filter(r -> !presentes.contains(r)).toList();
        if (presentes.size() + novasMeals.size() + novosRestaurantes.size() > MAX_ITENS)
            throw RegraNegocioException.invalido("Uma lista tem até " + MAX_ITENS + " itens.");
        Integer ultima = jdbc.queryForObject("select coalesce(max(ordem), 0) from lista_itens where lista_id = ?", Integer.class, id);
        inserir(id, ultima == null ? 0 : ultima, novasMeals, novosRestaurantes);
        jdbc.update("update listas set atualizada_em = ? where id = ?", Timestamp.from(clock.instant()), id);
        return consultar(usuarioId, id);
    }

    /** Salvar a lista de outra pessoa (idempotente). A própria lista já está em "minhas listas". */
    public void salvar(UUID usuarioId, UUID id) {
        if (donoDe(id).equals(usuarioId)) throw RegraNegocioException.invalido("A lista já é sua.");
        jdbc.update("insert into listas_salvas(usuario_id, lista_id, salva_em) values (?, ?, ?) on conflict do nothing",
                usuarioId, id, Timestamp.from(clock.instant()));
    }

    public void tirar(UUID usuarioId, UUID id) {
        donoDe(id);
        jdbc.update("delete from listas_salvas where usuario_id = ? and lista_id = ?", usuarioId, id);
    }

    private record Linha(UUID id, UUID dono, String titulo, String descricao, String username, String nome, boolean minha,
            long meals, long restaurantes) {}

    /** Minhas listas e as que salvei: as minhas primeiro, depois as salvas; cada grupo do mais recente. */
    @Transactional(readOnly = true)
    public PaginaResponse<ListaResumoResponse> minhas(UUID usuarioId, int pagina, int limite) {
        Paginacao.limite(limite);
        if (pagina < 0 || pagina > 10000) throw RegraNegocioException.invalido("Página fora do intervalo permitido.");
        var linhas = jdbc.query("""
                select l.id, l.dono_id, l.titulo, l.descricao, u.username, u.nome, (l.dono_id = ?) as minha,
                  (select count(*) from lista_itens i join meals m on m.id = i.meal_id
                   where i.lista_id = l.id and m.excluida_em is null) as meals,
                  (select count(*) from lista_itens i where i.lista_id = l.id and i.restaurante_id is not null) as restaurantes
                from listas l join usuarios u on u.id = l.dono_id
                left join listas_salvas s on s.lista_id = l.id and s.usuario_id = ?
                where l.dono_id = ? or s.usuario_id is not null
                order by (l.dono_id = ?) desc, coalesce(s.salva_em, l.atualizada_em) desc, l.id desc
                limit ? offset ?
                """, (rs, i) -> new Linha(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                rs.getString(4), rs.getString(5), rs.getString(6), rs.getBoolean(7), rs.getLong(8), rs.getLong(9)),
                usuarioId, usuarioId, usuarioId, usuarioId, limite, (long) pagina * limite);
        Long total = jdbc.queryForObject("""
                select count(*) from listas l left join listas_salvas s on s.lista_id = l.id and s.usuario_id = ?
                where l.dono_id = ? or s.usuario_id is not null""", Long.class, usuarioId, usuarioId);
        var listaIds = linhas.stream().map(Linha::id).toList();
        var fotosDaGrade = fotosDosItens(listaIds);
        var capas = fotos.capasDeListas(listaIds);
        var itens = linhas.stream().map(l -> new ListaResumoResponse(l.id(), l.titulo(), l.descricao(),
                new UsuarioResumoResponse(l.dono(), l.username(), l.nome()), l.minha(), capas.get(l.id()), l.meals(),
                l.restaurantes(), fotosDaGrade.getOrDefault(l.id(), List.of()))).toList();
        return new PaginaResponse<>(itens, pagina, total == null ? 0 : total);
    }

    /** Até 4 fotos por lista, na ordem dos itens: foto do 1º prato do post ou capa do restaurante (só aprovadas). */
    private Map<UUID, List<FotoPublicaResponse>> fotosDosItens(List<UUID> listaIds) {
        if (listaIds.isEmpty()) return Map.of();
        record Item(UUID lista, UUID meal, UUID restaurante) {}
        var itens = jdbc.query("""
                select lista_id, meal_id, restaurante_id from (
                  select i.lista_id, i.meal_id, i.restaurante_id,
                         row_number() over (partition by i.lista_id order by i.ordem) as n
                  from lista_itens i left join meals m on m.id = i.meal_id
                  where i.lista_id = any(?) and (i.meal_id is null or m.excluida_em is null)) x
                where n <= 8 order by lista_id, n
                """, (rs, i) -> new Item(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class)),
                (Object) listaIds.toArray(UUID[]::new));
        var mealIds = itens.stream().map(Item::meal).filter(Objects::nonNull).distinct().toList();
        Map<UUID, UUID> fotoDaMeal = new HashMap<>();
        if (!mealIds.isEmpty())
            jdbc.query("select meal_id, foto_id from dishes where ordem = 0 and foto_id is not null and meal_id = any(?)",
                    rs -> { fotoDaMeal.put(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)); },
                    (Object) mealIds.toArray(UUID[]::new));
        var aprovadas = fotos.aprovadasPorId(fotoDaMeal.values());
        Map<UUID, FotoPublicaResponse> capaDoRestaurante = new HashMap<>();
        for (RestauranteResumido r : resumos.montar(itens.stream().map(Item::restaurante).filter(Objects::nonNull).distinct().toList()))
            if (r.capa() != null) capaDoRestaurante.put(r.restaurante().id(), r.capa());
        Map<UUID, List<FotoPublicaResponse>> porLista = new HashMap<>();
        for (var item : itens) {
            var lista = porLista.computeIfAbsent(item.lista(), k -> new ArrayList<>());
            if (lista.size() >= FOTOS_NA_CAPA) continue;
            // Map.of() (sem fotos) não aceita get(null): post sem foto do 1º prato fica sem foto, sem consultar.
            UUID fotoId = item.meal() != null ? fotoDaMeal.get(item.meal()) : null;
            var foto = item.meal() != null ? (fotoId == null ? null : aprovadas.get(fotoId)) : capaDoRestaurante.get(item.restaurante());
            if (foto != null) lista.add(foto);
        }
        return porLista;
    }

    private void validarItens(List<UUID> mealIds, List<UUID> restauranteIds) {
        if (mealIds.size() + restauranteIds.size() > MAX_ITENS)
            throw RegraNegocioException.invalido("Uma lista tem até " + MAX_ITENS + " itens.");
        if (!mealIds.isEmpty()) {
            Integer ativas = jdbc.queryForObject("select count(*) from meals where excluida_em is null and id = any(?)",
                    Integer.class, (Object) mealIds.toArray(UUID[]::new));
            if (ativas == null || ativas != mealIds.size()) throw RegraNegocioException.invalido("Um dos posts não existe mais.");
        }
        if (!restauranteIds.isEmpty()) {
            Integer existentes = jdbc.queryForObject("select count(*) from restaurantes where id = any(?)",
                    Integer.class, (Object) restauranteIds.toArray(UUID[]::new));
            if (existentes == null || existentes != restauranteIds.size())
                throw RegraNegocioException.invalido("Um dos restaurantes não existe.");
        }
    }

    private void inserir(UUID listaId, int depoisDe, List<UUID> mealIds, List<UUID> restauranteIds) {
        int ordem = depoisDe;
        for (UUID meal : mealIds)
            jdbc.update("insert into lista_itens(lista_id, ordem, meal_id) values (?, ?, ?)", listaId, ++ordem, meal);
        for (UUID restaurante : restauranteIds)
            jdbc.update("insert into lista_itens(lista_id, ordem, restaurante_id) values (?, ?, ?)", listaId, ++ordem, restaurante);
    }

    private UUID donoDe(UUID id) {
        return jdbc.query("select dono_id from listas where id = ?", (rs, i) -> rs.getObject(1, UUID.class), id)
                .stream().findFirst().orElseThrow(RegraNegocioException::inexistente);
    }

    private static List<UUID> distintos(List<UUID> ids) {
        return ids == null ? List.of() : List.copyOf(new LinkedHashSet<>(ids));
    }
}
