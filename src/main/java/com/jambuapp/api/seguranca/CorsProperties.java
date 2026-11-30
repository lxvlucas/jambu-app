package com.jambuapp.api.seguranca;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** JAMBU_CORS_ORIGENS: origens de navegador permitidas, separadas por vírgula. Vazia = nenhuma. */
@ConfigurationProperties("jambu.cors")
public record CorsProperties(List<String> origens) {
    public CorsProperties {
        origens = origens == null ? List.of()
                : origens.stream().map(String::strip).filter(o -> !o.isEmpty()).toList();
    }
}
