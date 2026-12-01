package com.jambuapp.api.comum;

import java.lang.reflect.RecordComponent;
import java.util.*;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.type.filter.AssignableTypeFilter;

/**
 * Fase 3: contrato da API em OpenAPI, versionado em docs/openapi.json (de onde o app gera os tipos). Só existe com
 * springdoc.api-docs.enabled=true (desligado por padrão: nada disto carrega em produção).
 *
 * <p>Regra de obrigatórios e nulos, para o app gerar tipos exatos a partir de records:
 * <ul>
 *   <li>Resposta: todo campo é obrigatório (o Jackson sempre o escreve); campo {@code @Nullable} aceita {@code null}.
 *       Record com {@code @JsonInclude(NON_NULL)} omite o campo nulo: o {@code @Nullable} fica opcional (sem
 *       {@code null}) e o resto continua obrigatório.</li>
 *   <li>Pedido (nome termina em {@code Request}): obrigatório só o que tem {@code @NotNull}, {@code @NotBlank} ou
 *       {@code @NotEmpty}.</li>
 * </ul>
 */
@Configuration
@ConditionalOnProperty(name = "springdoc.api-docs.enabled", havingValue = "true")
class ContratoOpenApiConfig {
    static final String BEARER = "bearer";
    private static final String PACOTE = "com.jambuapp.api";

    @Bean
    OpenAPI contratoJambu() {
        return new OpenAPI()
                .info(new Info().title("Jambu API").version("1"))
                .components(new Components().addSecuritySchemes(BEARER,
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER));
    }

    @Bean
    OpenApiCustomizer obrigatoriosENulos() {
        Map<String, Class<?>> records = recordsDoProjeto();
        return api -> {
            if (api.getComponents() == null || api.getComponents().getSchemas() == null) return;
            api.getComponents().getSchemas().forEach((nome, schema) -> {
                Class<?> tipo = classePara(nome, records);
                if (tipo != null && schema.getProperties() != null) aplicar(tipo, schema);
            });
        };
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void aplicar(Class<?> tipo, Schema<?> schema) {
        boolean pedido = tipo.getSimpleName().endsWith("Request");
        var inclusao = tipo.getAnnotation(JsonInclude.class);
        boolean omiteNulos = inclusao != null && inclusao.value() == JsonInclude.Include.NON_NULL;
        Map<String, Schema> propriedades = (Map) schema.getProperties();
        List<String> obrigatorios = new ArrayList<>();
        for (RecordComponent componente : tipo.getRecordComponents()) {
            String nome = componente.getName();
            Schema propriedade = propriedades.get(nome);
            if (propriedade == null) continue;
            if (pedido) {
                if (exigido(tipo, nome)) obrigatorios.add(nome);
            } else {
                boolean anulavel = componente.getAnnotatedType().isAnnotationPresent(Nullable.class);
                if (!anulavel) obrigatorios.add(nome);
                else if (!omiteNulos) {
                    obrigatorios.add(nome);
                    propriedades.put(nome, aceitandoNulo(propriedade));
                }
            }
        }
        schema.setRequired(obrigatorios.isEmpty() ? null : obrigatorios);
    }

    private static boolean exigido(Class<?> tipo, String campo) {
        try {
            var f = tipo.getDeclaredField(campo);
            return f.isAnnotationPresent(NotNull.class) || f.isAnnotationPresent(NotBlank.class) || f.isAnnotationPresent(NotEmpty.class);
        } catch (NoSuchFieldException ex) {
            return false;
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Schema aceitandoNulo(Schema propriedade) {
        if (propriedade.get$ref() != null)
            return new Schema().anyOf(List.of(new Schema().$ref(propriedade.get$ref()), new Schema().types(Set.of("null"))));
        Set<String> tipos = new LinkedHashSet<>();
        if (propriedade.getTypes() != null) tipos.addAll(propriedade.getTypes());
        else if (propriedade.getType() != null) tipos.add(propriedade.getType());
        tipos.add("null");
        propriedade.setTypes(tipos);
        return propriedade;
    }

    /** Schema genérico (ex.: PaginaCursorMealResponse) cai no record genérico cujo nome é prefixo. */
    private static Class<?> classePara(String schema, Map<String, Class<?>> records) {
        var exato = records.get(schema);
        if (exato != null) return exato;
        return records.values().stream()
                .filter(c -> c.getTypeParameters().length > 0 && schema.startsWith(c.getSimpleName()))
                .max(Comparator.comparingInt(c -> c.getSimpleName().length())).orElse(null);
    }

    private static Map<String, Class<?>> recordsDoProjeto() {
        var scanner = new ClassPathScanningCandidateComponentProvider(false) {
            @Override protected boolean isCandidateComponent(org.springframework.beans.factory.annotation.AnnotatedBeanDefinition d) {
                return true;
            }
        };
        scanner.addIncludeFilter(new AssignableTypeFilter(Record.class));
        Map<String, Class<?>> mapa = new HashMap<>();
        for (var definicao : scanner.findCandidateComponents(PACOTE)) {
            try {
                Class<?> c = Class.forName(definicao.getBeanClassName(), false, ContratoOpenApiConfig.class.getClassLoader());
                if (c.isRecord()) mapa.putIfAbsent(c.getSimpleName(), c);
            } catch (ClassNotFoundException ex) {
                throw new IllegalStateException(ex);
            }
        }
        return mapa;
    }
}
