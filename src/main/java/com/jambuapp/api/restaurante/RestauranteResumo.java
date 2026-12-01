package com.jambuapp.api.restaurante;

import org.jspecify.annotations.Nullable;
import java.util.UUID;

public record RestauranteResumo(UUID id, @Nullable String nome, @Nullable String bairro, @Nullable String endereco, @Nullable Double latitude, @Nullable Double longitude,
        @Nullable CategoriaRestaurante categoria, OrigemRestaurante origem, SituacaoRestaurante situacao,
        @Nullable String googlePlaceId, @Nullable String overtureId, @Nullable String atribuicaoCatalogo, long versao) {
    public static RestauranteResumo de(Restaurante r) {
        return new RestauranteResumo(r.getId(), r.getNome(), r.getBairro(), r.getEndereco(), r.getLatitude(), r.getLongitude(),
                r.getCategoria(), r.getOrigem(), r.getSituacao(), r.getGooglePlaceId(), r.getOvertureId(),
                r.getAtribuicaoOverture(), r.getVersao());
    }
}
