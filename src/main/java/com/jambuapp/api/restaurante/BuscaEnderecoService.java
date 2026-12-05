package com.jambuapp.api.restaurante;

import java.util.List;
import java.util.UUID;
import com.jambuapp.api.restaurante.places.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/**
 * Busca de endereço do "Onde fica?" (E2): a pessoa digita para chegar na área e arrasta o mapa para ajustar.
 * Sugestões e ponto do Google só são exibidos ou movem a câmera; nada daqui é guardado nem logado.
 */
@Service
@Transactional(propagation = Propagation.NEVER)
public class BuscaEnderecoService {
    private final ProvedorEnderecos google;
    private final CotaPlacesService cota;
    private final AreaCatalogo area;
    public BuscaEnderecoService(ProvedorEnderecos google, CotaPlacesService cota, AreaCatalogo area) {
        this.google = google; this.cota = cota; this.area = area;
    }
    /** Mesmo limite por pessoa (1 por segundo e diário) e mesma cota diária da busca de restaurantes no Google. */
    public SugestoesEnderecoResponse sugerir(UUID usuarioId, String termo, UUID tokenSessao) {
        String bloqueio = cota.verificarBusca(usuarioId);
        if (bloqueio != null) return new SugestoesEnderecoResponse(List.of(), bloqueio, null);
        try {
            var sugestoes = google.sugerirEnderecos(termo, tokenSessao);
            return sugestoes.isEmpty()
                    ? new SugestoesEnderecoResponse(List.of(), "SEM_RESULTADOS", null)
                    : new SugestoesEnderecoResponse(sugestoes, "DISPONIVEL", "Google Maps");
        } catch (PlacesException ex) {
            return new SugestoesEnderecoResponse(List.of(), ex.estado(), null);
        }
    }
    /**
     * Mesmo limite por pessoa das sugestões: sem ele, uma pessoa sozinha esgotaria a cota diária de todo mundo. Quem
     * escolhe no mesmo segundo da última busca recebe AGUARDE e o app tenta de novo. Fecha a sessão do autocomplete.
     */
    public LocalEnderecoResponse localizar(UUID usuarioId, String googlePlaceId, UUID tokenSessao) {
        String bloqueio = cota.verificarBusca(usuarioId);
        if (bloqueio != null) return new LocalEnderecoResponse(null, null, bloqueio);
        try {
            var ponto = google.localizar(googlePlaceId, tokenSessao);
            return area.contem(ponto.latitude(), ponto.longitude())
                    ? new LocalEnderecoResponse(ponto.latitude(), ponto.longitude(), "DISPONIVEL")
                    : new LocalEnderecoResponse(null, null, "FORA_DA_AREA");
        } catch (PlacesException ex) {
            return new LocalEnderecoResponse(null, null, ex.estado());
        }
    }
}
