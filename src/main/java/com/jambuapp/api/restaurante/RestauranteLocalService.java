package com.jambuapp.api.restaurante;

import java.math.*;
import java.util.*;
import com.jambuapp.api.comum.RegraNegocioException;
import com.jambuapp.api.meal.MealRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Fronteira transacional exclusivamente local: nenhum provedor HTTP nesta classe. */
@Service
@Transactional(readOnly = true)
public class RestauranteLocalService {
    private final RestauranteRepository restaurantes;
    private final MealRepository meals;
    public RestauranteLocalService(RestauranteRepository restaurantes, MealRepository meals) {
        this.restaurantes = restaurantes; this.meals = meals;
    }
    public DadosLocais consultar(UUID id) {
        return dados(restaurantes.findById(id).orElseThrow(RegraNegocioException::inexistente));
    }
    public Optional<UUID> porGoogle(String placeId) {
        return restaurantes.findByGooglePlaceId(placeId).map(Restaurante::getId);
    }
    /** E3: restaurantes (rejeitados inclusive) já ligados a estas sugestões do Google, para a busca não repetir o lugar. */
    public List<RestauranteResumo> ligadosAoGoogle(Collection<String> googlePlaceIds) {
        if (googlePlaceIds.isEmpty()) return List.of();
        return restaurantes.findByGooglePlaceIdIn(googlePlaceIds).stream()
                .map(RestauranteResumo::de).toList();
    }
    /** Nota média e quantidade de avaliações de cada restaurante, na mesma ordem, numa consulta (sem capa). */
    public List<RestauranteResumido> comNotas(List<RestauranteResumo> lista) {
        if (lista.isEmpty()) return List.of();
        Map<UUID, MealRepository.EstatisticaRestaurante> estatisticas = new HashMap<>();
        meals.estatisticas(lista.stream().map(RestauranteResumo::id).toList())
                .forEach(e -> estatisticas.put(e.getRestauranteId(), e));
        return lista.stream().map(r -> {
            var e = estatisticas.get(r.id());
            return new RestauranteResumido(r, null, e == null ? null : e.getNotaMedia().setScale(2, RoundingMode.HALF_UP),
                    e == null ? 0 : e.getQuantidade());
        }).toList();
    }
    /** Busca no catálogo separada em fortes e fracas (no máximo 5), na ordem da consulta. */
    public BuscaLocal buscar(String termo) {
        String normalizado = NomesRestaurantes.normalizar(termo);
        if (normalizado.isEmpty()) return new BuscaLocal(List.of(), List.of());
        var candidatos = restaurantes.buscarCandidatos(normalizado, normalizado + "%", NomesRestaurantes.consultaPrefixos(normalizado));
        Map<UUID, Restaurante> porId = new HashMap<>();
        restaurantes.findAllById(candidatos.stream().map(RestauranteRepository.CandidatoBusca::getId).toList())
                .forEach(r -> porId.put(r.getId(), r));
        List<RestauranteResumo> fortes = new ArrayList<>();
        List<RestauranteResumo> fracas = new ArrayList<>();
        for (var c : candidatos) {
            var r = porId.get(c.getId());
            if (r == null) continue;
            if (c.getForte()) fortes.add(RestauranteResumo.de(r));
            else if (fracas.size() < BuscaLocal.MAXIMO_FRACAS) fracas.add(RestauranteResumo.de(r));
        }
        return new BuscaLocal(List.copyOf(fortes), List.copyOf(fracas));
    }
    /**
     * "Você está aqui?" (T11, P-08): até 10 lugares em 150 m do ponto; sem nenhum, amplia para 500 m. Só o banco,
     * e o ponto não é guardado. O retângulo usa o índice do pin; a distância exata corta o que fica nos cantos.
     */
    public RestaurantesProximosResponse proximos(double latitude, double longitude) {
        double deltaLat = 500 / 111320.0;
        double deltaLon = deltaLat / Math.cos(Math.toRadians(latitude));
        var itens = restaurantes.proximos(latitude - deltaLat, latitude + deltaLat, longitude - deltaLon, longitude + deltaLon)
                .stream()
                .map(r -> new RestauranteProximo(RestauranteResumo.de(r),
                        Math.round(NomesRestaurantes.distancia(latitude, longitude, r.getLatitude(), r.getLongitude()))))
                .filter(i -> i.distanciaMetros() <= 500)
                .sorted(Comparator.comparingLong(RestauranteProximo::distanciaMetros)
                        .thenComparing(i -> i.restaurante().id()))
                .toList();
        boolean algumEm150 = !itens.isEmpty() && itens.getFirst().distanciaMetros() <= 150;
        return new RestaurantesProximosResponse(itens.stream()
                .filter(i -> !algumEm150 || i.distanciaMetros() <= 150).limit(10).toList());
    }
    public void exigirExistente(UUID id) {
        if (!restaurantes.existsById(id)) throw RegraNegocioException.inexistente();
    }
    public void exigirSelecionavel(UUID id) {
        restaurantes.findById(id).orElseThrow(RegraNegocioException::inexistente).exigirSelecionavel();
    }
    private DadosLocais dados(Restaurante r) {
        var estatistica = meals.estatisticas(List.of(r.getId())).stream().findFirst().orElse(null);
        return new DadosLocais(RestauranteResumo.de(r),
                estatistica == null ? null : estatistica.getNotaMedia().setScale(2, RoundingMode.HALF_UP),
                estatistica == null ? 0 : estatistica.getQuantidade(),
                estatistica == null ? 0 : estatistica.getQuantidadePratos(),
                estatistica == null ? null : estatistica.getUltimaAvaliacaoEm());
    }
    public record DadosLocais(RestauranteResumo restaurante, BigDecimal notaMedia, long quantidadeAvaliacoes,
            long quantidadePratos, java.time.Instant ultimaAvaliacaoEm) {}
}
