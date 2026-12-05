package com.jambuapp.api.restaurante.places;

import static org.assertj.core.api.Assertions.*;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Endereço curto da miniatura do mapa, no estilo "Av. Litorânea, 8 - Quintas do Calhau" (só exibido, nunca guardado). */
class EnderecoCurtoTest {
    private static ComponenteEndereco c(String longo, String curto, String... tipos) {
        return new ComponenteEndereco(longo, curto, List.of(tipos));
    }
    private static final ComponenteEndereco RUA = c("Avenida Litorânea", "Av. Litorânea", "route");
    private static final ComponenteEndereco NUMERO = c("8", "8", "street_number");
    private static final ComponenteEndereco BAIRRO = c("Quintas do Calhau", "Quintas do Calhau", "sublocality_level_1", "sublocality", "political");
    private static final ComponenteEndereco CIDADE = c("São Luís", "São Luís", "administrative_area_level_2", "political");

    @Test void ruaNumeroEBairro() {
        assertThat(EnderecoCurto.de(List.of(NUMERO, RUA, BAIRRO, CIDADE))).isEqualTo("Av. Litorânea, 8 - Quintas do Calhau");
    }
    @Test void semNumeroFicaRuaEBairro() {
        assertThat(EnderecoCurto.de(List.of(RUA, BAIRRO, CIDADE))).isEqualTo("Av. Litorânea - Quintas do Calhau");
    }
    @Test void bairroPeloTipoNeighborhood() {
        var bairro = c("Renascença", "Renascença", "neighborhood", "political");
        assertThat(EnderecoCurto.de(List.of(RUA, bairro))).isEqualTo("Av. Litorânea - Renascença");
    }
    @Test void semBairroFicaSoARua() {
        assertThat(EnderecoCurto.de(List.of(NUMERO, RUA, CIDADE))).isEqualTo("Av. Litorânea, 8");
    }
    @Test void semRuaFicaSoOBairro() {
        assertThat(EnderecoCurto.de(List.of(BAIRRO, CIDADE))).isEqualTo("Quintas do Calhau");
    }
    @Test void ruaSemNomeDoGoogleNaoConta() {
        // O Google devolve "Unnamed Road" para trechos sem nome: não é endereço que a pessoa reconheça.
        var semNome = c("Unnamed Road", "Unnamed Road", "route");
        assertThat(EnderecoCurto.de(List.of(semNome, BAIRRO))).isEqualTo("Quintas do Calhau");
    }
    @Test void semRuaNemBairroNaoHaEndereco() {
        assertThat(EnderecoCurto.de(List.of(CIDADE))).isNull();
        assertThat(EnderecoCurto.de(List.of())).isNull();
    }
}
