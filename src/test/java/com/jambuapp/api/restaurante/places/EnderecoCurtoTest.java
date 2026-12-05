package com.jambuapp.api.restaurante.places;

import static org.assertj.core.api.Assertions.*;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Endereço do ponto em duas linhas, "Av. Litorânea, 8" / "Quintas do Calhau, São Luís" (só exibido, nunca guardado). */
class EnderecoCurtoTest {
    private static ComponenteEndereco c(String longo, String curto, String... tipos) {
        return new ComponenteEndereco(longo, curto, List.of(tipos));
    }
    private static final ComponenteEndereco RUA = c("Avenida Litorânea", "Av. Litorânea", "route");
    private static final ComponenteEndereco NUMERO = c("8", "8", "street_number");
    private static final ComponenteEndereco BAIRRO = c("Quintas do Calhau", "Quintas do Calhau", "sublocality_level_1", "sublocality", "political");
    private static final ComponenteEndereco CIDADE = c("São Luís", "São Luís", "administrative_area_level_2", "political");

    private static EnderecoCurto e(String rua, String regiao) { return new EnderecoCurto(rua, regiao); }

    @Test void ruaComNumeroEmCimaBairroECidadeEmbaixo() {
        assertThat(EnderecoCurto.de(List.of(NUMERO, RUA, BAIRRO, CIDADE))).isEqualTo(e("Av. Litorânea, 8", "Quintas do Calhau, São Luís"));
    }
    @Test void semNumeroFicaSoARua() {
        assertThat(EnderecoCurto.de(List.of(RUA, BAIRRO, CIDADE))).isEqualTo(e("Av. Litorânea", "Quintas do Calhau, São Luís"));
    }
    @Test void bairroPeloTipoNeighborhoodECidadePorLocality() {
        var bairro = c("Renascença", "Renascença", "neighborhood", "political");
        var cidade = c("São José de Ribamar", "São José de Ribamar", "locality", "political");
        assertThat(EnderecoCurto.de(List.of(RUA, bairro, cidade))).isEqualTo(e("Av. Litorânea", "Renascença, São José de Ribamar"));
    }
    @Test void semBairroEmbaixoFicaSoACidade() {
        assertThat(EnderecoCurto.de(List.of(NUMERO, RUA, CIDADE))).isEqualTo(e("Av. Litorânea, 8", "São Luís"));
    }
    @Test void semCidadeEmbaixoFicaSoOBairro() {
        assertThat(EnderecoCurto.de(List.of(RUA, BAIRRO))).isEqualTo(e("Av. Litorânea", "Quintas do Calhau"));
    }
    @Test void semRuaOBairroSobeEACidadeFicaEmbaixo() {
        assertThat(EnderecoCurto.de(List.of(BAIRRO, CIDADE))).isEqualTo(e("Quintas do Calhau", "São Luís"));
    }
    @Test void ruaSemNomeDoGoogleNaoConta() {
        // O Google devolve "Unnamed Road" para trechos sem nome: não é endereço que a pessoa reconheça.
        var semNome = c("Unnamed Road", "Unnamed Road", "route");
        assertThat(EnderecoCurto.de(List.of(semNome, BAIRRO, CIDADE))).isEqualTo(e("Quintas do Calhau", "São Luís"));
    }
    @Test void soACidadeNaoEEndereco() {
        assertThat(EnderecoCurto.de(List.of(CIDADE))).isNull();
        assertThat(EnderecoCurto.de(List.of())).isNull();
    }
}
