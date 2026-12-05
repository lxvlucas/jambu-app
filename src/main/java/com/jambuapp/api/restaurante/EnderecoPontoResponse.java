package com.jambuapp.api.restaurante;

import org.jspecify.annotations.Nullable;

/**
 * Endereço curto do ponto confirmado no mapa, só para exibir na miniatura (nunca guardado).
 * estado: DISPONIVEL, SEM_RESULTADOS, FORA_DA_AREA, AGUARDE, LIMITE_DIARIO, COTA_ESGOTADA, DESATIVADO ou INDISPONIVEL.
 * atribuicao: "Google Maps" sempre que endereco vier do Google; null quando não há endereço.
 */
public record EnderecoPontoResponse(@Nullable String endereco, String estado, @Nullable String atribuicao) {}
