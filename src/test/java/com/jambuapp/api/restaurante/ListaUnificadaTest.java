package com.jambuapp.api.restaurante;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import com.jambuapp.api.restaurante.places.SugestaoLugar;
import org.junit.jupiter.api.Test;

/** E3: a busca devolve uma lista só, estilo Uber (nome em cima, rua e bairro embaixo), Jambu antes do Google. */
class ListaUnificadaTest {
    @Test
    void jambuPrimeiroComNotaDepoisGoogleComNomeEEndereco() {
        var aka = resumido("Aka Sushi", "Av. Litorânea, 8", "Calhau", null, new BigDecimal("4.50"), 3);
        var google = new SugestaoLugar("ChIJ_outro", "Akatsuki, Rua Grande, Centro", "Akatsuki", "Rua Grande, Centro");

        var lista = ListaUnificada.montar(List.of(aka), List.of(), List.of(), List.of(google));

        assertThat(lista).extracting(ResultadoBusca::tipo).containsExactly(TipoResultadoBusca.JAMBU, TipoResultadoBusca.GOOGLE);
        var jambu = lista.get(0);
        assertThat(jambu.nome()).isEqualTo("Aka Sushi");
        assertThat(jambu.endereco()).isEqualTo("Av. Litorânea, 8, Calhau");
        assertThat(jambu.restaurante()).isEqualTo(aka.restaurante());
        assertThat(jambu.notaMedia()).isEqualByComparingTo("4.50");
        assertThat(jambu.quantidadeAvaliacoes()).isEqualTo(3);
        var externo = lista.get(1);
        assertThat(externo.nome()).isEqualTo("Akatsuki");
        assertThat(externo.endereco()).isEqualTo("Rua Grande, Centro");
        assertThat(externo.googlePlaceId()).isEqualTo("ChIJ_outro");
        assertThat(externo.restaurante()).isNull();
        assertThat(externo.notaMedia()).isNull();
    }

    @Test
    void sugestaoDoGoogleJaNaListaDoJambuNaoRepete() {
        var aka = resumido("Aka Sushi", null, "Calhau", "ChIJ_aka", null, 0);
        var mesmo = new SugestaoLugar("ChIJ_aka", "Aka Sushi, Calhau", "Aka Sushi", "Calhau");

        var lista = ListaUnificada.montar(List.of(aka), List.of(), List.of(aka), List.of(mesmo));

        assertThat(lista).hasSize(1);
        assertThat(lista.get(0).tipo()).isEqualTo(TipoResultadoBusca.JAMBU);
        assertThat(lista.get(0).endereco()).isEqualTo("Calhau");
    }

    @Test
    void sugestaoLigadaAUmRestauranteForaDaBuscaViraOItemDoJambuNoFimDoGrupo() {
        var achado = resumido("Aka Sushi", null, null, null, null, 0);
        var ligado = resumido("Ponto do Açaí", "Rua do Sol, 10", "Centro", "ChIJ_acai", new BigDecimal("4.00"), 1);
        var sugestaoLigada = new SugestaoLugar("ChIJ_acai", "Açaí do Ponto, Centro", "Açaí do Ponto", "Centro");
        var nova = new SugestaoLugar("ChIJ_novo", "Akaya, Renascença", "Akaya", "Renascença");

        var lista = ListaUnificada.montar(List.of(achado), List.of(), List.of(ligado), List.of(sugestaoLigada, nova));

        assertThat(lista).extracting(ResultadoBusca::nome).containsExactly("Aka Sushi", "Ponto do Açaí", "Akaya");
        assertThat(lista).extracting(ResultadoBusca::tipo)
                .containsExactly(TipoResultadoBusca.JAMBU, TipoResultadoBusca.JAMBU, TipoResultadoBusca.GOOGLE);
        // Sem endereço nem bairro, a segunda linha fica vazia (e não "null").
        assertThat(lista.get(0).endereco()).isNull();
    }

    @Test
    void semGoogleFicaSoOCatalogo() {
        var aka = resumido("Aka Sushi", "Av. Litorânea, 8", null, null, null, 0);
        assertThat(ListaUnificada.montar(List.of(aka), List.of(), List.of(), List.of()))
                .extracting(ResultadoBusca::endereco).containsExactly("Av. Litorânea, 8");
    }

    @Test
    void sugestaoLigadaAUmRestauranteRejeitadoSomeDaLista() {
        // Escolher esse lugar daria 409 na seleção: melhor nem mostrar.
        var rejeitado = resumido("Lugar fechado", null, null, "ChIJ_fechado", null, 0, SituacaoRestaurante.REJEITADO);
        var sugestao = new SugestaoLugar("ChIJ_fechado", "Lugar fechado, Centro", "Lugar fechado", "Centro");

        assertThat(ListaUnificada.montar(List.of(), List.of(), List.of(rejeitado), List.of(sugestao))).isEmpty();
    }

    @Test
    void restauranteLigadoSemNomeProprioMostraONomeEOEnderecoDaSugestao() {
        // O Google não deixa guardar o nome; só exibimos o da sugestão nesta resposta.
        var semNome = resumido(null, null, null, "ChIJ_sem_nome", null, 0);
        var sugestao = new SugestaoLugar("ChIJ_sem_nome", "Aka Sushi, Calhau", "Aka Sushi", "Calhau");

        var item = ListaUnificada.montar(List.of(), List.of(), List.of(semNome), List.of(sugestao)).get(0);

        assertThat(item.tipo()).isEqualTo(TipoResultadoBusca.JAMBU);
        assertThat(item.nome()).isEqualTo("Aka Sushi");
        assertThat(item.endereco()).isEqualTo("Calhau");
    }

    // E4: fortes → ligados ao Google → Google → fracas (só sem nenhuma forte).
    @Test
    void fortesDepoisGoogleESemFracasQuandoHaForte() {
        var mister = resumido("Mister Burger", null, "Parque Shalom", null, null, 0);
        var castelo = resumido("Castelo Burger", null, "Monte Castelo", null, null, 0);
        var google = new SugestaoLugar("ChIJ_mister", "Mister Burger, Av. dos Holandeses", "Mister Burger", "Av. dos Holandeses");

        var lista = ListaUnificada.montar(List.of(mister), List.of(castelo), List.of(), List.of(google));

        assertThat(lista).extracting(ResultadoBusca::nome).containsExactly("Mister Burger", "Mister Burger");
        assertThat(lista).extracting(ResultadoBusca::tipo).containsExactly(TipoResultadoBusca.JAMBU, TipoResultadoBusca.GOOGLE);
    }

    @Test
    void semForteAsFracasVemDepoisDoGoogle() {
        var night = resumido("Burger Night", null, "Calhau", null, null, 0);
        var google = new SugestaoLugar("ChIJ_outro", "Burger Nite, Centro", "Burger Nite", "Centro");

        var lista = ListaUnificada.montar(List.of(), List.of(night), List.of(), List.of(google));

        assertThat(lista).extracting(ResultadoBusca::nome).containsExactly("Burger Nite", "Burger Night");
        assertThat(lista).extracting(ResultadoBusca::tipo).containsExactly(TipoResultadoBusca.GOOGLE, TipoResultadoBusca.JAMBU);
    }

    @Test
    void fracaConfirmadaPeloGoogleSobeParaForte() {
        var night = resumido("Burger Night", null, "Calhau", "ChIJ_night", null, 0);
        var outra = resumido("Burguer Nit", null, "Centro", null, null, 0);
        var google = new SugestaoLugar("ChIJ_night", "Burger Night, Calhau", "Burger Night", "Calhau");

        var lista = ListaUnificada.montar(List.of(), List.of(night, outra), List.of(), List.of(google));

        // A confirmada vira forte; com uma forte, as outras fracas somem.
        assertThat(lista).extracting(ResultadoBusca::nome).containsExactly("Burger Night");
        assertThat(lista.get(0).tipo()).isEqualTo(TipoResultadoBusca.JAMBU);
    }

    private static RestauranteResumido resumido(String nome, String endereco, String bairro, String googlePlaceId,
            BigDecimal nota, long quantidade) {
        return resumido(nome, endereco, bairro, googlePlaceId, nota, quantidade, SituacaoRestaurante.ATIVO);
    }

    private static RestauranteResumido resumido(String nome, String endereco, String bairro, String googlePlaceId,
            BigDecimal nota, long quantidade, SituacaoRestaurante situacao) {
        var resumo = new RestauranteResumo(UUID.randomUUID(), nome, bairro, endereco, -2.49, -44.25, null,
                OrigemRestaurante.USUARIO, situacao, googlePlaceId, null, null, 0);
        return new RestauranteResumido(resumo, null, nota, quantidade);
    }
}
