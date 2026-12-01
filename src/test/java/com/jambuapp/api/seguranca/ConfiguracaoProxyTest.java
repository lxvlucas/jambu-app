package com.jambuapp.api.seguranca;

import static org.assertj.core.api.Assertions.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.env.PropertiesPropertySourceLoader;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;

class ConfiguracaoProxyTest {
    @Test
    void semVariavelDeAmbienteNaoConfiaEmCabecalhosEncaminhados() throws Exception {
        var env = new StandardEnvironment();
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        new PropertiesPropertySourceLoader().load("app", new ClassPathResource("application.properties"))
                .forEach(env.getPropertySources()::addLast);
        assertThat(env.getProperty("server.forward-headers-strategy")).isEqualTo("none");
    }

    @Test
    void estrategiaFrameworkDerrubaOBoot() {
        var env = new MockEnvironment().withProperty("server.forward-headers-strategy", "FRAMEWORK");
        assertThatIllegalStateException().isThrownBy(() -> new ConfiguracaoProxy(env))
                .withMessageContaining("JAMBU_FORWARD_HEADERS");
    }

    @ParameterizedTest
    @ValueSource(strings = {"none", "native", "NATIVE"})
    void estrategiasSegurasSobem(String valor) {
        assertThatNoException().isThrownBy(() ->
                new ConfiguracaoProxy(new MockEnvironment().withProperty("server.forward-headers-strategy", valor)));
    }
}
