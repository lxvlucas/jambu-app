package com.jambuapp.api.restaurante;

import org.jspecify.annotations.Nullable;

/**
 * Endereço do ponto confirmado no mapa, em duas linhas, só para exibir em "Adicionar restaurante" (nunca guardado).
 * rua: "Av. Litorânea, 8" (ou o bairro, quando não há rua). regiao: "Quintas do Calhau, São Luís".
 * estado: DISPONIVEL, SEM_RESULTADOS, FORA_DA_AREA, AGUARDE, LIMITE_DIARIO, COTA_ESGOTADA, DESATIVADO ou INDISPONIVEL.
 * atribuicao: "Google Maps" sempre que rua vier do Google; null quando não há endereço.
 */
public record EnderecoPontoResponse(@Nullable String rua, @Nullable String regiao, String estado, @Nullable String atribuicao) {
    static EnderecoPontoResponse sem(String estado) { return new EnderecoPontoResponse(null, null, estado, null); }
}
