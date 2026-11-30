package com.jambuapp.api.comum;

import static org.assertj.core.api.Assertions.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.mock.env.MockEnvironment;

class VerificacaoProducaoTest {
    final VerificacaoProducao verificacao = new VerificacaoProducao();

    @Test void foraDoPerfilProdNaoExigeNada() {
        assertThatNoException().isThrownBy(() -> verificacao.postProcessEnvironment(new MockEnvironment(), new SpringApplication()));
    }

    @Test void configuracaoCompletaSobe() {
        assertThatNoException().isThrownBy(() -> verificacao.postProcessEnvironment(completa(), new SpringApplication()));
    }

    @Test void faltandoVariaveisFalhaListandoSoOsNomes() {
        var env = completa()
                .withProperty("spring.datasource.password", "")
                .withProperty("jambu.auth.origem-web", "  ");
        assertThatIllegalStateException()
                .isThrownBy(() -> verificacao.postProcessEnvironment(env, new SpringApplication()))
                .withMessageContaining("JAMBU_DB_PASSWORD").withMessageContaining("JAMBU_AUTH_ORIGEM_WEB")
                .withMessageNotContaining("JAMBU_DB_URL")
                .withMessageNotContaining("senha-ficticia");
    }

    @Test void cookieInseguroFalha() {
        assertThatIllegalStateException()
                .isThrownBy(() -> verificacao.postProcessEnvironment(completa().withProperty("jambu.auth.cookie-seguro", "false"),
                        new SpringApplication()))
                .withMessageContaining("JAMBU_AUTH_COOKIE_SEGURO=true");
    }

    @Test void semProxyConfiavelTodosDividiriamOIpDoProxy() {
        assertThatIllegalStateException()
                .isThrownBy(() -> verificacao.postProcessEnvironment(completa().withProperty("server.forward-headers-strategy", "none"),
                        new SpringApplication()))
                .withMessageContaining("JAMBU_FORWARD_HEADERS=native");
    }

    @Test void bootComPerfilProdIncompletoParaAntesDeCriarBeans() {
        var app = new SpringApplication(VerificacaoProducaoTest.class);
        app.setWebApplicationType(org.springframework.boot.WebApplicationType.NONE);
        app.setAdditionalProfiles("prod");
        // Argumentos vencem variáveis da máquina: garante a ausência independente do ambiente.
        assertThatIllegalStateException()
                .isThrownBy(() -> app.run("--jambu.auth.origem-web=", "--spring.datasource.password="))
                .withMessageContaining("Configuração de produção incompleta")
                .withMessageContaining("JAMBU_AUTH_ORIGEM_WEB ausente")
                .withMessageContaining("JAMBU_DB_PASSWORD ausente");
    }

    private static MockEnvironment completa() {
        var env = new MockEnvironment()
                .withProperty("spring.datasource.url", "jdbc:postgresql://db.exemplo.test:5432/jambu")
                .withProperty("spring.datasource.username", "jambu_app")
                .withProperty("spring.datasource.password", "senha-ficticia")
                .withProperty("jambu.auth.chave-repeticao", "chave-ficticia")
                .withProperty("jambu.auth.origem-web", "https://app.jambu.test")
                .withProperty("jambu.auth.cookie-seguro", "true")
                .withProperty("server.forward-headers-strategy", "native");
        env.setActiveProfiles("prod");
        return env;
    }
}
