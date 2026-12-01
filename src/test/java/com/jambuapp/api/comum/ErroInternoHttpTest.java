package com.jambuapp.api.comum;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import java.net.URI;
import java.net.http.*;
import java.util.UUID;
import com.jambuapp.api.autenticacao.AutenticacaoService;
import com.jambuapp.api.autenticacao.ConfiguracaoAutenticacao;
import com.jambuapp.api.seguranca.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.bind.annotation.*;

/**
 * Tomcat real (o MockMvc não faz o error dispatch para /error), sem banco: as autoconfigurações
 * de dados ficam de fora e o AutenticacaoService é simulado. Fronteira: HTTP da API.
 */
@SpringBootTest(classes = ErroInternoHttpTest.App.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "jambu.auth.origem-web=https://web.jambu.test")
class ErroInternoHttpTest {
    static final String SEGREDO = "segredo-interno-42";
    @LocalServerPort int porta;
    @MockitoBean AutenticacaoService service;
    final HttpClient cliente = HttpClient.newHttpClient();

    @BeforeEach void sessaoValida() {
        when(service.validarAcesso(anyString())).thenReturn(new UsuarioAutenticado(UUID.randomUUID(), UUID.randomUUID(), "ana"));
    }

    @Test void excecaoSemHandlerViraProblemDetail500SemVazarMensagem() throws Exception {
        var resposta = get("/api/teste/falha", "Bearer qualquer");
        assertThat(resposta.statusCode()).isEqualTo(500);
        assertThat(resposta.headers().firstValue("Content-Type")).hasValueSatisfying(t -> assertThat(t).startsWith("application/problem+json"));
        assertThat(resposta.body()).contains("\"codigo\":\"erro_interno\"").doesNotContain(SEGREDO).doesNotContain("IllegalState");
    }

    @Test void semTokenContinua401() throws Exception {
        var resposta = get("/api/teste/falha", null);
        assertThat(resposta.statusCode()).isEqualTo(401);
        assertThat(resposta.body()).contains("autenticacao_necessaria");
    }

    @Test void accessDeniedNoControllerContinua403() throws Exception {
        var resposta = get("/api/teste/proibido", "Bearer qualquer");
        assertThat(resposta.statusCode()).isEqualTo(403);
        assertThat(resposta.body()).contains("acesso_negado");
    }

    @Test void origemWebInvalidaContinua403() throws Exception {
        var req = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + porta + "/api/auth/web/login"))
                .header("Origin", "https://evil.test").header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{}")).build();
        var resposta = cliente.send(req, HttpResponse.BodyHandlers.ofString());
        // Desde o P0-2 quem barra é o CorsFilter (corpo "Invalid CORS request"), antes do FiltroProtecaoAuth.
        assertThat(resposta.statusCode()).isEqualTo(403);
        assertThat(resposta.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
    }

    @Test void rotaInexistenteContinua404() throws Exception {
        assertThat(get("/api/nao-existe", "Bearer qualquer").statusCode()).isEqualTo(404);
    }

    @Test void metodoNaoSuportadoContinua405() throws Exception {
        var req = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + porta + "/api/teste/falha"))
                .header("Authorization", "Bearer qualquer").DELETE().build();
        assertThat(cliente.send(req, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(405);
    }

    private HttpResponse<String> get(String caminho, String autorizacao) throws Exception {
        var req = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + porta + caminho)).GET();
        if (autorizacao != null) req.header("Authorization", autorizacao);
        return cliente.send(req.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Configuration
    @EnableAutoConfiguration(excludeName = {
        "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration",
        "org.springframework.boot.jdbc.autoconfigure.DataSourceInitializationAutoConfiguration",
        "org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration",
        "org.springframework.boot.jdbc.autoconfigure.JdbcClientAutoConfiguration",
        "org.springframework.boot.jdbc.autoconfigure.JdbcTemplateAutoConfiguration",
        "org.springframework.boot.jdbc.autoconfigure.health.DataSourceHealthContributorAutoConfiguration",
        "org.springframework.boot.jdbc.autoconfigure.metrics.DataSourcePoolMetricsAutoConfiguration",
        "org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration",
        "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration",
        "org.springframework.boot.hibernate.autoconfigure.metrics.HibernateMetricsAutoConfiguration",
        "org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration"
    })
    @Import({SecurityConfig.class, LimiteAutenticacao.class, Configuracao.class, ConfiguracaoAutenticacao.class,
            ApiExceptionHandler.class, Rotas.class})
    static class App {}

    @RestController
    static class Rotas {
        @GetMapping("/api/teste/falha") String falha() { throw new IllegalStateException(SEGREDO); }
        @GetMapping("/api/teste/proibido") String proibido() {
            throw new org.springframework.security.access.AccessDeniedException(SEGREDO);
        }
    }
}
