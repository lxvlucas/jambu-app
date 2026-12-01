package com.jambuapp.api.restaurante;

import org.jspecify.annotations.Nullable;
import java.util.List;

public record CadastroRestauranteResponse(String situacao, @Nullable RestauranteResumo restaurante, List<CandidatoCadastro> candidatos) {
    public static CadastroRestauranteResponse selecionado(String situacao, Restaurante r) {
        r.exigirSelecionavel();
        return new CadastroRestauranteResponse(situacao, RestauranteResumo.de(r), List.of());
    }
}
