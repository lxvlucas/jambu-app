package com.jambuapp.api.restaurante.places;

import java.util.List;
import java.util.UUID;

/** Busca de endereço do "Onde fica?": digitar para chegar na área, arrastar para ajustar. Nada daqui é guardado. */
public interface ProvedorEnderecos {
    List<SugestaoEndereco> sugerirEnderecos(String termo, UUID tokenSessao);
    /** Fecha a sessão do autocomplete (as sugestões saem de graça). */
    Coordenada localizar(String placeId, UUID tokenSessao);
}
