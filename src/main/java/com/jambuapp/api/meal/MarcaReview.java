package com.jambuapp.api.meal;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.UUID;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jambuapp.api.comum.RegraNegocioException;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import jakarta.validation.constraints.NotNull;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Marcas da crítica (decisão 8, 01/12). Offsets em unidades UTF-16 sobre a crítica, iguais aos do TextInput e do
 * {@code String} do Java. No pedido e no banco, a marca "dish" aponta para a posição do prato; na resposta, para o id.
 */
public final class MarcaReview {
    private MarcaReview() {}

    static final int TAMANHO_MAXIMO_LINK = 2048;

    public enum Tipo {
        @JsonProperty("bold") BOLD,
        @JsonProperty("italic") ITALIC,
        @JsonProperty("link") LINK,
        @JsonProperty("dish") DISH
    }

    /** Pedido: start/end validados no servidor (não por anotação) para a mensagem dizer o motivo. */
    public record Pedido(@NotNull Tipo type, @NotNull Integer start, @NotNull Integer end, String url, Integer dishIndex) {}

    /** Resposta: url só no link, dishId só na marca de prato. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Resposta(Tipo type, int start, int end, String url, UUID dishId) {}

    /** Forma guardada em meals.review_marcas. */
    record Gravada(Tipo type, int start, int end, String url, Integer dishIndex) {
        Resposta resposta(List<Dish> dishes) {
            return new Resposta(type, start, end, url, dishIndex == null ? null : dishes.get(dishIndex).getId());
        }
    }

    /** Confere uma marca contra a crítica (já sem espaços nas pontas) e a quantidade de pratos do pedido. */
    static Gravada validar(Pedido marca, String review, int quantidadePratos) {
        if (marca.start() < 0 || marca.end() > review.length() || marca.end() <= marca.start())
            throw RegraNegocioException.invalido("Marca fora do texto da crítica.");
        return switch (marca.type()) {
            case BOLD, ITALIC -> {
                if (marca.url() != null || marca.dishIndex() != null) throw RegraNegocioException.invalido("Marca inválida.");
                yield new Gravada(marca.type(), marca.start(), marca.end(), null, null);
            }
            case LINK -> {
                if (marca.dishIndex() != null || !linkSeguro(marca.url()))
                    throw RegraNegocioException.invalido("Use um link https:// válido.");
                yield new Gravada(marca.type(), marca.start(), marca.end(), marca.url(), null);
            }
            case DISH -> {
                if (marca.url() != null || marca.dishIndex() == null || marca.dishIndex() < 0 || marca.dishIndex() >= quantidadePratos)
                    throw RegraNegocioException.invalido("A marca aponta para um prato que não está na publicação.");
                yield new Gravada(marca.type(), marca.start(), marca.end(), null, marca.dishIndex());
            }
        };
    }

    /** Só https, com host e sem usuário/senha (nada de javascript:, data:, http: ou https://user:pass@host). */
    static boolean linkSeguro(String url) {
        if (url == null || url.length() > TAMANHO_MAXIMO_LINK) return false;
        try {
            var uri = new URI(url);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null && !uri.getHost().isBlank()
                    && uri.getRawUserInfo() == null;
        } catch (URISyntaxException ex) {
            return false;
        }
    }

    /** Lista de marcas ↔ JSON da coluna jsonb. */
    @Converter
    static class ConversorJson implements AttributeConverter<List<Gravada>, String> {
        private static final JsonMapper JSON = JsonMapper.builder().build();
        private static final TypeReference<List<Gravada>> TIPO = new TypeReference<>() {};
        @Override public String convertToDatabaseColumn(List<Gravada> marcas) {
            return JSON.writeValueAsString(marcas == null ? List.of() : marcas);
        }
        @Override public List<Gravada> convertToEntityAttribute(String json) {
            return json == null || json.isBlank() ? List.of() : List.copyOf(JSON.readValue(json, TIPO));
        }
    }
}
