package com.jambuapp.api.comum;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.Profiles;

/**
 * No perfil prod, recusa subir meio configurado. Roda antes de criar qualquer bean (DataSource,
 * Flyway), depois de carregar application-prod.properties. A mensagem cita só nomes de variáveis.
 */
public class VerificacaoProducao implements EnvironmentPostProcessor, Ordered {
    private static final Map<String, String> OBRIGATORIAS = new LinkedHashMap<>();
    static {
        OBRIGATORIAS.put("spring.datasource.url", "JAMBU_DB_URL");
        OBRIGATORIAS.put("spring.datasource.username", "JAMBU_DB_USER");
        OBRIGATORIAS.put("spring.datasource.password", "JAMBU_DB_PASSWORD");
        OBRIGATORIAS.put("jambu.auth.chave-repeticao", "JAMBU_AUTH_CHAVE_REPETICAO");
        OBRIGATORIAS.put("jambu.auth.origem-web", "JAMBU_AUTH_ORIGEM_WEB");
    }

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment env, SpringApplication app) {
        if (!env.acceptsProfiles(Profiles.of("prod"))) return;
        var problemas = new ArrayList<String>();
        OBRIGATORIAS.forEach((propriedade, variavel) -> {
            String valor = env.getProperty(propriedade);
            if (valor == null || valor.isBlank()) problemas.add(variavel + " ausente");
        });
        if (!"true".equalsIgnoreCase(env.getProperty("jambu.auth.cookie-seguro", "").strip()))
            problemas.add("exige JAMBU_AUTH_COOKIE_SEGURO=true");
        if (!"native".equalsIgnoreCase(env.getProperty("server.forward-headers-strategy", "").strip()))
            problemas.add("exige JAMBU_FORWARD_HEADERS=native (atrás do proxy, senão todos dividem o IP do proxy)");
        if (!problemas.isEmpty())
            throw new IllegalStateException("Configuração de produção incompleta: " + String.join("; ", problemas) + ".");
    }

    @Override public int getOrder() { return Ordered.LOWEST_PRECEDENCE; }
}
