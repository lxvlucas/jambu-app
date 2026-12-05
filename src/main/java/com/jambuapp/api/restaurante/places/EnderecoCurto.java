package com.jambuapp.api.restaurante.places;

import java.util.List;

/**
 * Endereço do ponto em duas linhas: rua ("Av. Litorânea, 8") e região ("Quintas do Calhau, São Luís"), montado a
 * partir dos componentes do Geocoding. Só para exibir em "Adicionar restaurante": os termos do Google não deixam
 * guardar endereço.
 */
public record EnderecoCurto(String rua, String regiao) {
    /** Ordem de preferência do bairro: em São Luís o Google costuma usar sublocality_level_1. */
    private static final List<String> TIPOS_BAIRRO = List.of("sublocality_level_1", "neighborhood", "sublocality");
    /** Cidade: locality quando o Google manda; em São Luís costuma vir só administrative_area_level_2. */
    private static final List<String> TIPOS_CIDADE = List.of("locality", "administrative_area_level_2");

    /** Null quando não há rua nem bairro: só a cidade não ajuda a reconhecer o lugar. */
    public static EnderecoCurto de(List<ComponenteEndereco> componentes) {
        // Rua na forma curta ("Av. Litorânea"), como o Google mostra nos próprios endereços.
        String rua = textoCurto(componentes, "route");
        if ("Unnamed Road".equalsIgnoreCase(rua)) rua = null;
        String numero = textoLongo(componentes, "street_number");
        String bairro = primeiro(componentes, TIPOS_BAIRRO);
        String cidade = primeiro(componentes, TIPOS_CIDADE);
        if (rua == null) return bairro == null ? null : new EnderecoCurto(bairro, cidade);
        String linha = numero == null ? rua : rua + ", " + numero;
        String regiao = bairro == null ? cidade : cidade == null ? bairro : bairro + ", " + cidade;
        return new EnderecoCurto(linha, regiao);
    }

    private static String primeiro(List<ComponenteEndereco> componentes, List<String> tipos) {
        for (String tipo : tipos) {
            String texto = textoLongo(componentes, tipo);
            if (texto != null) return texto;
        }
        return null;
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
