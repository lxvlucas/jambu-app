package com.jambuapp.api.restaurante.places;

import java.math.*;
import java.util.*;
import com.jambuapp.api.restaurante.CotaPlacesService;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reverse geocoding (Geocoding API v4, SKU "Geocoding"): devolve "rua, número - bairro" de um ponto para a miniatura
 * do mapa. O texto é só exibido: os termos do Google não deixam guardar endereço, e nada daqui vai para o banco ou log.
 * Usa a mesma chave e a mesma cota diária do Places.
 */
@Component
@EnableConfigurationProperties(GeocodingProperties.class)
public class GoogleGeocodingAdapter implements GeocodificadorReverso {
    /** Só os componentes: sem placeId, location ou formattedAddress. */
    public static final String MASCARA = "results.addressComponents";
    private final GeocodingProperties config;
    private final ChamadaGoogle google;

    public GoogleGeocodingAdapter(PlacesProperties places, GeocodingProperties config, JsonMapper json, CotaPlacesService cota) {
        this.config = config;
        this.google = new ChamadaGoogle(places, json, cota);
    }

    @Override
    public EnderecoCurto endereco(double latitude, double longitude) {
        String caminho = "./geocode/location/" + coordenada(latitude) + "," + coordenada(longitude) + "?languageCode=pt-BR&regionCode=BR";
        var node = google.executar(config.baseUrl().resolve(caminho), MASCARA, null, true);
        if (!node.isObject() || (node.has("results") && !node.path("results").isArray())) throw PlacesException.respostaInvalida();
        for (var resultado : node.path("results")) {
            var endereco = EnderecoCurto.de(componentes(resultado));
            if (endereco != null) return endereco;
        }
        return null;
    }

    private static List<ComponenteEndereco> componentes(JsonNode resultado) {
        List<ComponenteEndereco> lista = new ArrayList<>();
        for (var c : resultado.path("addressComponents")) {
            List<String> tipos = new ArrayList<>();
            for (var t : c.path("types")) if (t.isString()) tipos.add(t.asString());
            lista.add(new ComponenteEndereco(texto(c, "longText"), texto(c, "shortText"), tipos));
        }
        return lista;
    }
    private static String texto(JsonNode node, String campo) {
        var valor = node.path(campo);
        return valor.isString() ? valor.asString() : null;
    }
    /** Ponto decimal sempre e no máximo 6 casas (~10 cm): o Google não precisa de mais, e nunca sai notação científica. */
    private static String coordenada(double valor) {
        return BigDecimal.valueOf(valor).setScale(6, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }
}
