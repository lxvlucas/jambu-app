package com.jambuapp.api.restaurante;

import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import com.jambuapp.api.restaurante.places.SugestaoLugar;
import org.jspecify.annotations.Nullable;

/**
 * Junta o catálogo e o Google numa lista só (E3/E4), sem banco nem HTTP. Ordem: fortes do catálogo (batem o que foi
 * digitado) → restaurantes nossos que o Google confirmou pelo place_id (contam como fortes; uma fraca confirmada sobe)
 * → sugestões do Google ainda não cadastradas → fracas (só parecidas), e estas só quando não há nenhuma forte.
 * Sugestão ligada a um restaurante rejeitado some (escolhê-la daria 409); nada aparece repetido.
 */
final class ListaUnificada {
    private ListaUnificada() {}

    /**
     * @param fortes          busca local que bate o termo, já com nota média
     * @param fracas          busca local só parecida (erro de digitação), já com nota média
     * @param ligadosAoGoogle restaurantes nossos (rejeitados inclusive) cujo place_id apareceu nas sugestões
     * @param google          sugestões do autocomplete
     */
    static List<ResultadoBusca> montar(List<RestauranteResumido> fortes, List<RestauranteResumido> fracas,
            List<RestauranteResumido> ligadosAoGoogle, List<SugestaoLugar> google) {
        Map<String, RestauranteResumido> porPlaceId = Stream.of(fortes, fracas, ligadosAoGoogle).flatMap(List::stream)
                .filter(r -> r.restaurante().googlePlaceId() != null)
                .collect(Collectors.toMap(r -> r.restaurante().googlePlaceId(), r -> r, (primeiro, outro) -> primeiro));
        Set<UUID> naLista = new HashSet<>();
        List<ResultadoBusca> lista = new ArrayList<>();
        List<ResultadoBusca> externos = new ArrayList<>();
        for (var r : fortes)
            if (naLista.add(r.restaurante().id())) lista.add(doJambu(r));
        for (var sugestao : google) {
            var ligado = porPlaceId.get(sugestao.googlePlaceId());
            if (ligado == null) externos.add(doGoogle(sugestao));
            else if (ligado.restaurante().situacao() != SituacaoRestaurante.REJEITADO && naLista.add(ligado.restaurante().id()))
                lista.add(doJambu(ligado, sugestao));
        }
        boolean semForte = lista.isEmpty();
        lista.addAll(externos);
        if (semForte)
            for (var r : fracas)
                if (naLista.add(r.restaurante().id())) lista.add(doJambu(r));
        return List.copyOf(lista);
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
