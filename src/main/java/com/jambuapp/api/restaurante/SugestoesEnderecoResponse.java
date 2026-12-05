package com.jambuapp.api.restaurante;

import java.util.List;
import com.jambuapp.api.restaurante.places.SugestaoEndereco;
import org.jspecify.annotations.Nullable;

/**
 * Sugestões de endereço para mover o mapa, só exibidas (nunca guardadas).
 * estado: DISPONIVEL, SEM_RESULTADOS, AGUARDE, LIMITE_DIARIO, COTA_ESGOTADA, DESATIVADO ou INDISPONIVEL.
 * atribuicao: "Google Maps" quando há sugestões.
 */
public record SugestoesEnderecoResponse(List<SugestaoEndereco> sugestoes, String estado, @Nullable String atribuicao) {}
