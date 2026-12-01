package com.jambuapp.api.comum;

import static org.assertj.core.api.Assertions.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.core.env.Environment;

/**
 * Perfil prod carregado de verdade (application-prod.properties), sem autoconfiguração e sem banco:
 * só o Environment. Fronteira: o que o Hikari vai ler em produção.
 */
class PoolProducaoTest {

    @Test void perfilProdLeConfiguracaoDoPoolComPadroes() {
        var env = ambienteProd();
        assertThat(env.getProperty("spring.datasource.hikari.maximum-pool-size")).isEqualTo("3");
        assertThat(env.getProperty("spring.datasource.hikari.minimum-idle")).isEqualTo("0");
        assertThat(env.getProperty("spring.datasource.hikari.idle-timeout")).isEqualTo("60s");
        assertThat(env.getProperty("spring.datasource.hikari.max-lifetime")).isEqualTo("4m");
        assertThat(env.getProperty("spring.datasource.hikari.keepalive-time")).isEqualTo("2m");
        assertThat(env.getProperty("spring.datasource.hikari.connection-timeout")).isEqualTo("45s");
    }

    @Test void variaveisDeAmbienteSobrescrevemOPool() {
        var env = ambienteProd("--JAMBU_DB_POOL_MAXIMO=5", "--JAMBU_DB_POOL_TIMEOUT_CONEXAO=60s");
        assertThat(env.getProperty("spring.datasource.hikari.maximum-pool-size")).isEqualTo("5");
        assertThat(env.getProperty("spring.datasource.hikari.connection-timeout")).isEqualTo("60s");
    }

    private static Environment ambienteProd(String... extras) {
        var app = new SpringApplication(PoolProducaoTest.class);
        app.setWebApplicationType(WebApplicationType.NONE);
        app.setAdditionalProfiles("prod");
        var base = new String[] {
            "--spring.datasource.url=jdbc:postgresql://db.exemplo.test:5432/jambu",
            "--spring.datasource.username=jambu_app",
            "--spring.datasource.password=senha-ficticia",
            "--jambu.auth.chave-repeticao=chave-ficticia",
            "--jambu.auth.origem-web=https://app.jambu.test",
            "--jambu.auth.cookie-seguro=true",
            "--server.forward-headers-strategy=native"
        };
        var args = java.util.stream.Stream.concat(java.util.Arrays.stream(base), java.util.Arrays.stream(extras))
                .toArray(String[]::new);
        try (var contexto = app.run(args)) {
            return contexto.getEnvironment();
        }
    }
}
