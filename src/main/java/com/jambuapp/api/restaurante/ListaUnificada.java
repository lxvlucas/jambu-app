package com.jambuapp.api.restaurante;

import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import com.jambuapp.api.restaurante.places.SugestaoLugar;
import org.jspecify.annotations.Nullable;

/**
 * Junta o catálogo e o Google numa lista só (E3), sem banco nem HTTP: o Jambu vem primeiro, na ordem da busca local;
 * a sugestão do Google cujo place_id já está ligado a um restaurante nosso vira esse restaurante (no fim do grupo do
 * Jambu, se ainda não estava na lista) e nunca aparece repetida; ligada a um restaurante rejeitado, some (escolhê-la
 * daria 409); o resto do Google vem depois, na ordem do Google.
 */
final class ListaUnificada {
    private ListaUnificada() {}

    /**
     * @param catalogo        resultado da busca local, já com nota média
     * @param ligadosAoGoogle restaurantes nossos (rejeitados inclusive) cujo place_id apareceu nas sugestões
     * @param google          sugestões do autocomplete
     */
    static List<ResultadoBusca> montar(List<RestauranteResumido> catalogo, List<RestauranteResumido> ligadosAoGoogle,
            List<SugestaoLugar> google) {
        Map<String, RestauranteResumido> porPlaceId = Stream.concat(catalogo.stream(), ligadosAoGoogle.stream())
                .filter(r -> r.restaurante().googlePlaceId() != null)
                .collect(Collectors.toMap(r -> r.restaurante().googlePlaceId(), r -> r, (primeiro, outro) -> primeiro));
        Set<UUID> naLista = new HashSet<>();
        List<ResultadoBusca> jambu = new ArrayList<>();
        List<ResultadoBusca> externos = new ArrayList<>();
        for (var r : catalogo)
            if (naLista.add(r.restaurante().id())) jambu.add(doJambu(r));
        for (var sugestao : google) {
            var ligado = porPlaceId.get(sugestao.googlePlaceId());
            if (ligado == null) externos.add(doGoogle(sugestao));
            else if (ligado.restaurante().situacao() != SituacaoRestaurante.REJEITADO && naLista.add(ligado.restaurante().id()))
                jambu.add(doJambu(ligado, sugestao));
        }
        jambu.addAll(externos);
        return List.copyOf(jambu);
    }

    private static ResultadoBusca doJambu(RestauranteResumido r) {
        var resumo = r.restaurante();
        return new ResultadoBusca(TipoResultadoBusca.JAMBU, resumo.nome(), juntar(resumo.endereco(), resumo.bairro()),
                resumo, null, r.notaMedia(), r.quantidadeAvaliacoes());
    }

    /**
     * Restaurante ligado sem nome próprio (o Google não deixa guardar o nome dele): mostra nome e endereço da sugestão
     * só nesta resposta, para a linha não sair em branco.
     */
    private static ResultadoBusca doJambu(RestauranteResumido r, SugestaoLugar sugestao) {
        var item = doJambu(r);
        if (item.nome() != null) return item;
        return new ResultadoBusca(item.tipo(), sugestao.nome(), item.endereco() != null ? item.endereco() : sugestao.endereco(),
                item.restaurante(), null, item.notaMedia(), item.quantidadeAvaliacoes());
    }

    private static ResultadoBusca doGoogle(SugestaoLugar s) {
        return new ResultadoBusca(TipoResultadoBusca.GOOGLE, s.nome(), s.endereco(), null, s.googlePlaceId(), null, 0);
    }

    /** "Av. Litorânea, 8, Calhau"; sem os dois, null (a linha de baixo fica vazia). */
    private static @Nullable String juntar(@Nullable String endereco, @Nullable String bairro) {
        String texto = Stream.of(endereco, bairro).filter(p -> p != null && !p.isBlank()).map(String::strip)
                .collect(Collectors.joining(", "));
        return texto.isEmpty() ? null : texto;
    }
}
