package com.jambuapp.api;

import static org.assertj.core.api.Assertions.*;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import com.jambuapp.api.autenticacao.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Fase 3: o contrato da API fica versionado em docs/openapi.json, de onde o app gera os tipos. Se o código mudar o
 * contrato e o arquivo não, este teste falha. Para regerar: mvn -o "-Djambu.openapi.regerar=true" "-Dtest=ContratoOpenApiTest" test
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(JambuApiApplicationTests.TestConfig.class)
@TestPropertySource(properties = "springdoc.api-docs.enabled=true")
class ContratoOpenApiTest {
    private static final Path ARQUIVO = Path.of("docs", "openapi.json");
    private static final String SENHA = "Senha-ficticia-123!";
    @Autowired AutenticacaoService auth;
    @Autowired JsonMapper json;
    @LocalServerPort int porta;

    @Test
    void contratoVersionadoIgualAoGerado() throws Exception {
        JsonNode gerado = gerado();
        if (Boolean.getBoolean("jambu.openapi.regerar")) {
            // Chaves em ordem alfabética: o schema de JsonNode vem de reflexão e muda de ordem a cada geração.
            Files.writeString(ARQUIVO, json.rebuild().enable(SerializationFeature.INDENT_OUTPUT).build()
                    .writeValueAsString(ordenado(gerado)) + "\n", StandardCharsets.UTF_8);
        }
        assertThat(ARQUIVO).as("docs/openapi.json ausente: rode com -Djambu.openapi.regerar=true").exists();
        assertThat(json.readTree(Files.readString(ARQUIVO, StandardCharsets.UTF_8)))
                .as("O contrato mudou: regere docs/openapi.json (-Djambu.openapi.regerar=true) e os tipos do app.")
                .isEqualTo(gerado);
    }

    @Test
    void schemasTemNomesUnicosECamposObrigatoriosDoCard() throws Exception {
        JsonNode schemas = gerado().path("components").path("schemas");
        List<String> nomes = new ArrayList<>();
        schemas.propertyNames().forEach(nomes::add);
        // Nomes genéricos de records aninhados colidiriam no OpenAPI (o schema usa o nome simples).
        assertThat(nomes).contains("MealResponse", "DishResponse", "AutorCard", "RestauranteCard", "MarcaReviewRequest",
                "MarcaReviewResponse", "RestauranteProximo", "CandidatoCadastro", "ComentarioResponse", "LinkResponse")
                .doesNotContain("Candidato", "Item", "Pedido", "Resposta");
        assertThat(texto(schemas.path("MealResponse").path("required"))).contains("id", "autor", "restaurante", "dishes",
                "reviewMarks", "curtidas", "comentarios", "curtidaPorMim", "seguindoAutor", "publicadaEm", "versao");
        assertThat(texto(schemas.path("DishResponse").path("required"))).contains("id", "nome", "nota", "preco", "foto");
        // @Nullable vira "null" no tipo (escalar) ou anyOf com null (referência).
        assertThat(texto(schemas.path("MealResponse").path("properties").path("review").path("type"))).contains("string", "null");
        assertThat(texto(schemas.path("MealResponse").path("properties").path("curtidas").path("type"))).doesNotContain("null");
        assertThat(schemas.path("AutorCard").path("properties").path("avatar").path("anyOf").toString()).contains("\"null\"");
        // Pedido: obrigatório só o que tem @NotNull/@NotBlank/@NotEmpty.
        assertThat(texto(schemas.path("MealRequest").path("required"))).containsExactlyInAnyOrder("restauranteId", "dishes");
        assertThat(texto(schemas.path("DishRequest").path("required"))).containsExactlyInAnyOrder("nome", "nota", "fotoId");
        // NON_NULL: o campo @Nullable some do JSON (opcional e sem "null"); o resto continua obrigatório.
        assertThat(texto(schemas.path("MarcaReviewResponse").path("required"))).containsExactlyInAnyOrder("type", "start", "end");
        assertThat(schemas.path("MarcaReviewResponse").path("properties").path("url").path("type").asString()).isEqualTo("string");
        assertThat(gerado().path("components").path("securitySchemes").has("bearer")).isTrue();
    }

    /** Cópia com as chaves de cada objeto em ordem alfabética (listas mantêm a ordem: ela tem significado). */
    private JsonNode ordenado(JsonNode no) {
        if (no.isObject()) {
            var copia = json.createObjectNode();
            new TreeSet<>(no.propertyNames()).forEach(chave -> copia.set(chave, ordenado(no.get(chave))));
            return copia;
        }
        if (no.isArray()) {
            var copia = json.createArrayNode();
            no.forEach(item -> copia.add(ordenado(item)));
            return copia;
        }
        return no;
    }

    private static List<String> texto(JsonNode lista) {
        List<String> valores = new ArrayList<>();
        lista.forEach(v -> valores.add(v.asString()));
        return valores;
    }

    private JsonNode gerado() throws Exception {
        String nome = "contrato_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        auth.cadastrar(new CadastroRequest(nome, nome + "@example.test", "Pessoa de teste", SENHA));
        String token = auth.login(new LoginRequest(nome, SENHA)).token();
        var pedido = HttpRequest.newBuilder(URI.create("http://localhost:" + porta + "/v3/api-docs"))
                .timeout(Duration.ofSeconds(15)).header("Authorization", "Bearer " + token).GET().build();
        try (var cliente = HttpClient.newHttpClient()) {
            var resposta = cliente.send(pedido, HttpResponse.BodyHandlers.ofString());
            assertThat(resposta.statusCode()).isEqualTo(200);
            JsonNode raiz = json.readTree(resposta.body());
            // A porta muda a cada execução: fica fora do arquivo versionado.
            ((tools.jackson.databind.node.ObjectNode) raiz).remove("servers");
            return raiz;
        }
    }
}
