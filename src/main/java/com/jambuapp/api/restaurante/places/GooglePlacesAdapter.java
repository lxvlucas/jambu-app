package com.jambuapp.api.restaurante.places;

import java.util.*;
import java.util.concurrent.*;
import com.jambuapp.api.comum.RegraNegocioException;
import com.jambuapp.api.restaurante.AreaCatalogo;
import com.jambuapp.api.restaurante.CotaPlacesService;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
@EnableConfigurationProperties(PlacesProperties.class)
public class GooglePlacesAdapter implements ProvedorRestaurantes, ProvedorEnderecos {
    public static final String AUTOCOMPLETE_MASK = "suggestions.placePrediction.placeId,suggestions.placePrediction.text.text,"
            + "suggestions.placePrediction.structuredFormat,suggestions.placePrediction.types";
    /** Só id e types: SKU Essentials; nome e endereço do Google não podem ser guardados nem são usados (T02). */
    public static final String DETAILS_MASK = "id,types";
    /** No máximo 5 sugestões de endereço na tela (o Google costuma mandar até 5, mas não garante). */
    static final int MAXIMO_SUGESTOES_ENDERECO = 5;
    /** Sugestões de endereço (E2): id e o texto em duas partes; nada de tipos, nota ou fotos. */
    public static final String ENDERECOS_MASK = "suggestions.placePrediction.placeId,suggestions.placePrediction.structuredFormat";
    private final PlacesProperties config;
    private final JsonMapper json;
    private final ChamadaGoogle google;
    private final AreaCatalogo area;
    public GooglePlacesAdapter(PlacesProperties config, JsonMapper json, CotaPlacesService cota, AreaCatalogo area) {
        this.config = config;
        this.json = json;
        this.area = area;
        this.google = new ChamadaGoogle(config, json, cota);
    }
    /**
     * A 1ª chamada depois de subir gastava 2 a 3 s dos 3 s do timeout (JVM e TLS frios). Abre a conexão ao subir,
     * em segundo plano e sem chave: o Google responde 403, não cobra e nenhum segredo sai do servidor.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void aquecer() { aquecerConexao(); }
    CompletableFuture<?> aquecerConexao() {
        return google.aquecer(config.baseUrl().resolve("./places:autocomplete"));
    }
    @Override
    public List<SugestaoLugar> sugerir(String termo, UUID tokenSessao) {
        if (termo == null || termo.strip().length() < 2 || termo.length() > 100 || tokenSessao == null)
            throw RegraNegocioException.invalido("Informe termo de 2 a 100 caracteres e tokenSessao UUID do Places.");
        var node = autocomplete(termo, tokenSessao, AUTOCOMPLETE_MASK);
        List<SugestaoLugar> sugestoes = new ArrayList<>();
        for (var item : node.path("suggestions")) {
            var prediction = item.path("placePrediction");
            if (prediction.isMissingNode()) continue;
            String id = texto(prediction, "placeId");
            String descricao = texto(prediction.path("text"), "text");
            if (id == null || descricao == null) throw PlacesException.respostaInvalida();
            // E3: nome em cima e rua/bairro embaixo (structuredFormat); sem ele, o texto inteiro vira o nome.
            var formato = prediction.path("structuredFormat");
            String nome = texto(formato.path("mainText"), "text");
            if (tipos(prediction).stream().anyMatch(config.tiposAceitos()::contains))
                sugestoes.add(new SugestaoLugar(id, descricao, nome == null ? descricao : nome,
                        nome == null ? null : texto(formato.path("secondaryText"), "text")));
        }
        return List.copyOf(sugestoes);
    }
    @Override
    public DadosLugar consultar(String placeId, UUID tokenSessao) {
        validarPlaceId(placeId);
        String caminho = "places/" + placeId + "?languageCode=pt-BR&regionCode=BR"
                + (tokenSessao == null ? "" : "&sessionToken=" + tokenSessao);
        var node = executar(caminho, DETAILS_MASK, null);
        if (!placeId.equals(texto(node, "id")) || tipos(node).isEmpty())
            throw PlacesException.respostaInvalida();
        // Só serve para conferir se é lugar de comida; nada daqui é guardado além do place_id.
        return new DadosLugar(placeId, tipos(node));
    }
    @Override
    public List<String> buscarIds(String nome, double latitude, double longitude) {
        var corpo = Map.of("textQuery", nome, "languageCode", "pt-BR", "regionCode", "BR", "pageSize", 5,
                "locationBias", Map.of("circle", Map.of("center", Map.of("latitude", latitude, "longitude", longitude), "radius", 200)));
        // Text Search "IDs Only" (SKU Essentials IDs Only) é gratuita: não reserva a cota paga.
        var node = executar("places:searchText", "places.id", json.writeValueAsString(corpo), false);
        List<String> ids = new ArrayList<>();
        for (var lugar : node.path("places")) {
            String id = texto(lugar, "id");
            if (id != null && id.matches("[A-Za-z0-9_-]{1,1024}")) ids.add(id);
        }
        return List.copyOf(ids);
    }
    @Override
    public List<SugestaoEndereco> sugerirEnderecos(String termo, UUID tokenSessao) {
        if (termo == null || termo.strip().length() < 3 || termo.length() > 100 || tokenSessao == null)
            throw RegraNegocioException.invalido("Informe termo de 3 a 100 caracteres e tokenSessao UUID do Places.");
        // Sem filtro de tipo: rua, bairro e ponto de referência servem para chegar na área.
        var node = autocomplete(termo, tokenSessao, ENDERECOS_MASK);
        List<SugestaoEndereco> sugestoes = new ArrayList<>();
        for (var item : node.path("suggestions")) {
            var prediction = item.path("placePrediction");
            if (prediction.isMissingNode()) continue;
            String id = texto(prediction, "placeId");
            var formato = prediction.path("structuredFormat");
            String principal = texto(formato.path("mainText"), "text");
            if (id == null || principal == null) throw PlacesException.respostaInvalida();
            sugestoes.add(new SugestaoEndereco(id, principal, texto(formato.path("secondaryText"), "text")));
            if (sugestoes.size() == MAXIMO_SUGESTOES_ENDERECO) break;
        }
        return List.copyOf(sugestoes);
    }
    @Override
    public Coordenada localizar(String placeId, UUID tokenSessao) {
        validarPlaceId(placeId);
        // Place Details Essentials com só location: fecha a sessão do autocomplete; o ponto só move a câmera.
        String caminho = "places/" + placeId + "?languageCode=pt-BR&regionCode=BR"
                + (tokenSessao == null ? "" : "&sessionToken=" + tokenSessao);
        var local = executar(caminho, "location", null).path("location");
        if (!local.path("latitude").isNumber() || !local.path("longitude").isNumber()) throw PlacesException.respostaInvalida();
        return new Coordenada(local.path("latitude").asDouble(), local.path("longitude").asDouble());
    }
    private JsonNode autocomplete(String termo, UUID tokenSessao, String mascara) {
        var r = area.retangulo();
        var corpo = Map.of("input", termo.strip(), "sessionToken", tokenSessao.toString(),
                "languageCode", "pt-BR", "regionCode", "BR", "includedRegionCodes", List.of("br"),
                "includeQueryPredictions", false,
                // Restrição (não só viés) ao retângulo da área do catálogo: o Google não sugere lugares de fora.
                "locationRestriction", Map.of("rectangle", Map.of(
                        "low", Map.of("latitude", r.sul(), "longitude", r.oeste()),
                        "high", Map.of("latitude", r.norte(), "longitude", r.leste()))));
        var node = executar("places:autocomplete", mascara, json.writeValueAsString(corpo));
        if (!node.isObject() || (node.has("suggestions") && !node.path("suggestions").isArray())) throw PlacesException.respostaInvalida();
        return node;
    }
    public static void validarPlaceId(String id) {
        if (id == null || !id.matches("[A-Za-z0-9_-]{1,1024}")) throw RegraNegocioException.invalido("googlePlaceId inválido.");
    }
    private JsonNode executar(String caminho, String mascara, String corpo) {
        return executar(caminho, mascara, corpo, true);
    }
    private JsonNode executar(String caminho, String mascara, String corpo, boolean cobrar) {
        // O prefixo relativo impede que o ':' de places:autocomplete seja interpretado como esquema URI.
        return google.executar(config.baseUrl().resolve("./" + caminho), mascara, corpo, cobrar);
    }
    private static String texto(JsonNode node, String campo) {
        var valor = node.path(campo);
        return valor.isString() && !valor.asString().isBlank() ? valor.asString() : null;
    }
    private static List<String> tipos(JsonNode node) {
        List<String> tipos = new ArrayList<>();
        if (!node.path("types").isArray()) return tipos;
        for (var tipo : node.path("types")) if (tipo.isString()) tipos.add(tipo.asString());
        return List.copyOf(tipos);
    }
}
