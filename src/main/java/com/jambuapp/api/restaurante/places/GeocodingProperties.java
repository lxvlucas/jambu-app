package com.jambuapp.api.restaurante.places;

import java.net.URI;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Endereço do Geocoding v4. A chave, o timeout e o liga/desliga são os mesmos do Places (jambu.places.*). */
@Validated
@ConfigurationProperties("jambu.geocoding")
public record GeocodingProperties(@NotNull URI baseUrl) {
    public GeocodingProperties {
        if (baseUrl != null) {
            boolean google = "https".equals(baseUrl.getScheme()) && "geocode.googleapis.com".equals(baseUrl.getHost());
            boolean simulador = "http".equals(baseUrl.getScheme()) && "127.0.0.1".equals(baseUrl.getHost());
            if ((!google && !simulador) || baseUrl.getUserInfo() != null || baseUrl.getQuery() != null || baseUrl.getFragment() != null
                    || !baseUrl.getPath().equals("/v4/"))
                throw new IllegalArgumentException("Geocoding aceita o endpoint oficial ou simulador em 127.0.0.1, com caminho /v4/.");
        }
    }
}
