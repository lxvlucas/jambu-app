package com.jambuapp.api.restaurante;

import java.net.URI;
import java.util.*;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import com.jambuapp.api.comum.RegraNegocioException;
import com.jambuapp.api.restaurante.places.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@Transactional(propagation = Propagation.NEVER)
public class RestauranteService {
    private final RestauranteLocalService local;
    private final ProvedorRestaurantes places;
    private final CotaPlacesService cota;
    private final CasamentoOvertureService casamento;
    private final CatalogoProperties config;
    private final BuscasSemResultadoService semResultado;
    private final RestauranteSalvoService salvos;
    private final GeocodificadorReverso geocodificador;
    private final AreaCatalogo area;
    public RestauranteService(RestauranteLocalService local, ProvedorRestaurantes places, CotaPlacesService cota,
            CasamentoOvertureService casamento, CatalogoProperties config, BuscasSemResultadoService semResultado,
            RestauranteSalvoService salvos, GeocodificadorReverso geocodificador, AreaCatalogo area) {
        this.salvos = salvos;
        this.geocodificador = geocodificador;
        this.area = area;
        this.casamento = casamento;
        this.config = config;
        this.semResultado = semResultado;
        this.local = local; this.places = places; this.cota = cota;
    }
    public SugestoesRestaurantesResponse buscar(String termo, UUID tokenSessao) {
        return buscar(termo, tokenSessao, false, null);
    }
    /** Com menos que isso de resultados fortes no catálogo, a busca também pergunta ao Google (E4). */
    static final int FORTES_SEM_GOOGLE = 3;
    /**
     * Busca de restaurantes (E3/E4): catálogo primeiro; o Google só entra com 3+ letras e quando o catálogo traz menos
     * de {@value #FORTES_SEM_GOOGLE} fortes, ou quando a pessoa pede ({@code ampliar}, o "Buscar no Google Maps").
     * Assim, quanto mais restaurantes no catálogo, menos chamadas pagas ao Google.
     */
    public SugestoesRestaurantesResponse buscar(String termo, UUID tokenSessao, boolean ampliar, UUID usuarioId) {
        if (termo == null || termo.strip().length() < 2 || termo.length() > 100
                || NomesRestaurantes.normalizar(termo).length() < 2)
            throw RegraNegocioException.invalido("Informe termo de 2 a 100 caracteres.");
        UUID sessao = tokenSessao == null ? UUID.randomUUID() : tokenSessao;
        var busca = local.buscar(termo);
        if (busca.vazia()) semResultado.registrar(termo);
        if (NomesRestaurantes.normalizar(termo).length() < 3)
            return resposta(busca, List.of(), "TERMO_CURTO", false, sessao, null);
        if (!ampliar && busca.fortes().size() >= FORTES_SEM_GOOGLE)
            return resposta(busca, List.of(), "NAO_SOLICITADO", true, sessao, null);
        String bloqueio = usuarioId == null ? null : cota.verificarBusca(usuarioId);
        if (bloqueio != null) return resposta(busca, List.of(), bloqueio, !"LIMITE_DIARIO".equals(bloqueio), sessao, null);
        List<SugestaoLugar> externos;
        try {
            externos = places.sugerir(termo.strip(), sessao);
        } catch (PlacesException ex) {
            return resposta(busca, List.of(), ex.estado(), false, sessao, null);
        }
        return resposta(busca, externos, externos.isEmpty() ? "SEM_RESULTADOS" : "DISPONIVEL", false, sessao, "Google Maps");
    }
    /** Lista única (ver {@link ListaUnificada}) e as listas antigas do app (até o APK novo estar com todos). */
    private SugestoesRestaurantesResponse resposta(BuscaLocal busca, List<SugestaoLugar> externos,
            String estado, boolean podeVerMais, UUID sessao, @Nullable String atribuicao) {
        var ligados = local.ligadosAoGoogle(externos.stream().map(SugestaoLugar::googlePlaceId).toList());
        var comNotas = local.comNotas(Stream.of(busca.fortes(), busca.fracas(), ligados).flatMap(List::stream).toList());
        int fimFortes = busca.fortes().size();
        int fimFracas = fimFortes + busca.fracas().size();
        var resultados = ListaUnificada.montar(comNotas.subList(0, fimFortes), comNotas.subList(fimFortes, fimFracas),
                comNotas.subList(fimFracas, comNotas.size()), externos);
        // App antigo: "locais" são os do Jambu que a lista mostra; "itens", as sugestões que sobraram como GOOGLE.
        List<RestauranteResumo> locais = new ArrayList<>();
        Set<String> sobraram = new HashSet<>();
        for (var r : resultados) {
            if (r.tipo() == TipoResultadoBusca.JAMBU) locais.add(r.restaurante());
            else sobraram.add(r.googlePlaceId());
        }
        var itens = externos.stream().filter(s -> sobraram.contains(s.googlePlaceId())).toList();
        return new SugestoesRestaurantesResponse(resultados, locais, itens, estado, podeVerMais, true, sessao, atribuicao);
    }
    /** Compatibilidade: referências Google já existentes são reutilizadas sem HTTP. */
    public RestauranteResponse selecionar(SelecionarRestauranteRequest request) {
        GooglePlacesAdapter.validarPlaceId(request.googlePlaceId());
        var id = local.porGoogle(request.googlePlaceId()).or(() -> casar(request)).orElseThrow(() ->
                new RegraNegocioException(HttpStatus.UNPROCESSABLE_CONTENT, "cadastro_necessario",
                        "Informe nome, pin e categoria próprios em POST /api/restaurantes/cadastros."));
        local.exigirSelecionavel(id);
        return resposta(local.consultar(id));
    }
    /**
     * Caso (b) da RN-50 (T05): para cada escondido parecido com o texto digitado, pergunta ao Google, com o nosso
     * nome e o nosso ponto, se o lugar é o escolhido. Google fora do ar não impede o fluxo: vira caso (c).
     */
    private Optional<UUID> casar(SelecionarRestauranteRequest request) {
        if (!config.casamentoOverture() || request.textoBusca() == null) return Optional.empty();
        try {
            for (var c : casamento.candidatos(request.textoBusca()))
                if (places.buscarIds(c.nome(), c.latitude(), c.longitude()).contains(request.googlePlaceId()))
                    return casamento.criar(c.overtureId(), request.googlePlaceId());
        } catch (PlacesException ex) {
            return Optional.empty();
        }
        return Optional.empty();
    }
    /** O perfil nunca consulta o Google: a cota só afeta achar lugares novos. */
    public RestauranteResponse consultar(UUID id) {
        return resposta(local.consultar(id));
    }
    /** Perfil do restaurante para quem lê (com salvoPorMim). */
    public RestauranteResponse consultar(UUID id, UUID leitor) {
        var dados = local.consultar(id);
        return resposta(dados, salvos.salvoPor(leitor, id));
    }
    public void exigirExistente(UUID id) { local.exigirExistente(id); }
    /**
     * Endereço do ponto confirmado no mapa (rua e região em "Adicionar restaurante"). Só para exibir: o texto do
     * Google não é guardado. Usa o mesmo limite por pessoa da busca no Google e a mesma cota diária.
     */
    public EnderecoPontoResponse enderecoDoPonto(UUID usuarioId, double latitude, double longitude) {
        if (!area.contem(latitude, longitude)) return EnderecoPontoResponse.sem("FORA_DA_AREA");
        String bloqueio = cota.verificarBusca(usuarioId);
        if (bloqueio != null) return EnderecoPontoResponse.sem(bloqueio);
        try {
            var endereco = geocodificador.endereco(latitude, longitude);
            return endereco == null
                    ? EnderecoPontoResponse.sem("SEM_RESULTADOS")
                    : new EnderecoPontoResponse(endereco.rua(), endereco.regiao(), "DISPONIVEL", "Google Maps");
        } catch (PlacesException ex) {
            return EnderecoPontoResponse.sem(ex.estado());
        }
    }
    /** "Você está aqui?" nunca consulta o Google. */
    public RestaurantesProximosResponse proximos(double latitude, double longitude) {
        return local.proximos(latitude, longitude);
    }
    private RestauranteResponse resposta(RestauranteLocalService.DadosLocais dados) {
        return resposta(dados, false);
    }
    private RestauranteResponse resposta(RestauranteLocalService.DadosLocais dados, boolean salvoPorMim) {
        var r = dados.restaurante();
        return new RestauranteResponse(r.id(), r.googlePlaceId(), r.nome(), r.bairro(), r.endereco(),
                false, r.origem().name(), linkMaps(r), List.of(), null,
                dados.notaMedia(), dados.quantidadeAvaliacoes(), dados.quantidadePratos(), r.situacao(), r.latitude(), r.longitude(),
                r.categoria(), r.overtureId(), r.atribuicaoCatalogo(), r.versao(), dados.ultimaAvaliacaoEm(), salvoPorMim);
    }
    /** Maps URLs não exigem chave nem são cobradas; query_place_id prevalece sobre query. */
    static URI linkMaps(RestauranteResumo r) {
        String base = "https://www.google.com/maps/search/?api=1&query=";
        String ponto = r.latitude() == null || r.longitude() == null ? null : r.latitude() + "," + r.longitude();
        if (r.googlePlaceId() != null) {
            String consulta = r.nome() != null ? r.nome() : ponto != null ? ponto : "restaurante";
            return URI.create(base + codificar(consulta) + "&query_place_id=" + codificar(r.googlePlaceId()));
        }
        return ponto == null ? null : URI.create(base + codificar(ponto));
    }
    private static String codificar(String valor) {
        return java.net.URLEncoder.encode(valor, java.nio.charset.StandardCharsets.UTF_8).replace("+", "%20");
    }
}
