package com.jambuapp.api.comum;

import static org.assertj.core.api.Assertions.*;
import com.zaxxer.hikari.HikariConfig;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.Environment;

/**
 * Perfil prod carregado de verdade (application-prod.properties), sem banco. As propriedades são
 * ligadas a um HikariConfig real, como o Boot faz com o HikariDataSource: ler só o texto deixou
 * passar "45s" num campo que o Hikari só aceita em milissegundos (long), e o boot no Render quebrou.
 */
class PoolProducaoTest {

    @Test void perfilProdConfiguraOPoolComPadroesEmMilissegundos() {
        var pool = poolDe(ambienteProd());
        assertThat(pool.getMaximumPoolSize()).isEqualTo(3);
        assertThat(pool.getMinimumIdle()).isEqualTo(0);
        assertThat(pool.getIdleTimeout()).isEqualTo(60_000);
        assertThat(pool.getMaxLifetime()).isEqualTo(240_000);
        assertThat(pool.getKeepaliveTime()).isEqualTo(120_000).isLessThan(pool.getMaxLifetime());
        assertThat(pool.getConnectionTimeout()).isEqualTo(45_000);
    }

    @Test void variaveisDeAmbienteSobrescrevemOPool() {
        var pool = poolDe(ambienteProd("--JAMBU_DB_POOL_MAXIMO=5", "--JAMBU_DB_POOL_TIMEOUT_CONEXAO=60000"));
        assertThat(pool.getMaximumPoolSize()).isEqualTo(5);
        assertThat(pool.getConnectionTimeout()).isEqualTo(60_000);
    }

    @Test void duracaoComUnidadeERecusada() {
        // Documenta a armadilha: o Hikari não entende "45s"; a variável precisa vir em milissegundos.
        var env = ambienteProd("--JAMBU_DB_POOL_TIMEOUT_CONEXAO=45s");
        assertThatExceptionOfType(BindException.class).isThrownBy(() -> poolDe(env))
                .withMessageContaining("spring.datasource.hikari.connection-timeout");
    }

    private static HikariConfig poolDe(Environment env) {
        return Binder.get(env).bind("spring.datasource.hikari", Bindable.ofInstance(new HikariConfig())).get();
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
