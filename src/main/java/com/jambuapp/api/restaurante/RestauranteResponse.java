package com.jambuapp.api.restaurante;

import org.jspecify.annotations.Nullable;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;
import java.util.*;
import com.jambuapp.api.restaurante.places.AtribuicaoLugar;

/**
 * Perfil montado só com dados do Jambu. Os campos de dados externos continuam no contrato
 * por compatibilidade e vêm vazios; googleMapsUri é um link Maps URLs, sem chamada à API.
 * salvoPorMim: quem lê salvou o restaurante (false quando a consulta não tem leitor, ex.: seleção na publicação).
 * quantidadePratos: pratos avaliados nos posts ativos ("N avaliações · M pratos avaliados").
 */
public record RestauranteResponse(UUID id, @Nullable String googlePlaceId, @Nullable String nome, @Nullable String bairro, @Nullable String endereco,
        boolean dadosExternosDisponiveis, String origem, @Nullable URI googleMapsUri, List<AtribuicaoLugar> atribuicoes,
        @Nullable String atribuicaoGoogleMaps, @Nullable BigDecimal notaMedia, long quantidadeAvaliacoes,
        long quantidadePratos, SituacaoRestaurante situacao, @Nullable Double latitude, @Nullable Double longitude, @Nullable CategoriaRestaurante categoria,
        @Nullable String overtureId, @Nullable String atribuicaoCatalogo, long versao, @Nullable Instant ultimaAvaliacaoEm,
        boolean salvoPorMim) {}
