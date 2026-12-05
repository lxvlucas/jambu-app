package com.jambuapp.api.restaurante.places;

import java.util.List;

/**
 * Monta "Av. Litorânea, 8 - Quintas do Calhau" a partir dos componentes do Geocoding. Só para exibir na miniatura
 * do mapa: os termos do Google não deixam guardar endereço.
 */
public final class EnderecoCurto {
    /** Ordem de preferência do bairro: em São Luís o Google costuma usar sublocality_level_1. */
    private static final List<String> TIPOS_BAIRRO = List.of("sublocality_level_1", "neighborhood", "sublocality");
    private EnderecoCurto() {}

    public static String de(List<ComponenteEndereco> componentes) {
        // Rua na forma curta ("Av. Litorânea"), como o Google mostra nos próprios endereços.
        String rua = textoCurto(componentes, "route");
        if ("Unnamed Road".equalsIgnoreCase(rua)) rua = null;
        String numero = textoLongo(componentes, "street_number");
        String bairro = null;
        for (String tipo : TIPOS_BAIRRO) if (bairro == null) bairro = textoLongo(componentes, tipo);
        String linha = rua == null ? null : numero == null ? rua : rua + ", " + numero;
        if (linha == null) return bairro;
        return bairro == null ? linha : linha + " - " + bairro;
    }

    /** Forma curta do primeiro componente do tipo; sem ela, a longa. */
    private static String textoCurto(List<ComponenteEndereco> componentes, String tipo) {
        for (var c : componentes) {
            if (!c.tipos().contains(tipo)) continue;
            String texto = preenchido(c.curto()) != null ? c.curto() : c.longo();
            if (preenchido(texto) != null) return texto.strip();
        }
        return null;
    }
    private static String textoLongo(List<ComponenteEndereco> componentes, String tipo) {
        for (var c : componentes) if (c.tipos().contains(tipo) && preenchido(c.longo()) != null) return c.longo().strip();
        return null;
    }
    private static String preenchido(String texto) {
        return texto == null || texto.isBlank() ? null : texto;
    }
}
