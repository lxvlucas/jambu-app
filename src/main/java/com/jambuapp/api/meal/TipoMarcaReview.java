package com.jambuapp.api.meal;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Tipos de marca da crítica (decisão 8); no JSON em minúsculas, como no app. */
public enum TipoMarcaReview {
    @JsonProperty("bold") BOLD,
    @JsonProperty("italic") ITALIC,
    @JsonProperty("link") LINK,
    @JsonProperty("dish") DISH
}
