package com.jambuapp.api.seguranca;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import java.util.List;
import java.util.UUID;
import com.jambuapp.api.autenticacao.AutenticacaoService;
import com.jambuapp.api.autenticacao.ConfiguracaoAutenticacao;
import com.jambuapp.api.comum.Configuracao;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(controllers = CorsTest.Rotas.class, properties = {
    "jambu.cors.origens= https://app.jambu.test , ,https://admin.jambu.test",
    "jambu.auth.origem-web=https://web.jambu.test"
})
@Import({SecurityConfig.class, LimiteAutenticacao.class, Configuracao.class, ConfiguracaoAutenticacao.class, CorsTest.Rotas.class})
class CorsTest {
    static final String APP = "https://app.jambu.test", WEB = "https://web.jambu.test", INTRUSA = "https://evil.test";
    @Autowired MockMvc mvc;
    @MockitoBean AutenticacaoService service;

    @BeforeEach void sessaoValida() {
        when(service.validarAcesso(anyString())).thenReturn(new UsuarioAutenticado(UUID.randomUUID(), UUID.randomUUID(), "ana"));
    }

    @Test void origemPermitidaRecebeCabecalhosCors() throws Exception {
        mvc.perform(get("/api/teste").header(HttpHeaders.ORIGIN, APP).header(HttpHeaders.AUTHORIZATION, "Bearer x"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, APP))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, "Retry-After"));
    }

    @Test void origemNegadaRecebe403SemCabecalhoCors() throws Exception {
        mvc.perform(get("/api/teste").header(HttpHeaders.ORIGIN, INTRUSA).header(HttpHeaders.AUTHORIZATION, "Bearer x"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    @Test void origemWebDoCookieEntraNaAllowlist() throws Exception {
        mvc.perform(get("/api/teste").header(HttpHeaders.ORIGIN, WEB).header(HttpHeaders.AUTHORIZATION, "Bearer x"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, WEB));
    }

    @Test void preflightPassaSemAutenticacaoEmRotaProtegida() throws Exception {
        mvc.perform(options("/api/teste").header(HttpHeaders.ORIGIN, APP)
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "DELETE")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Authorization, Idempotency-Key, Content-Type"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, APP))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS, "GET,POST,PUT,DELETE"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_MAX_AGE, "3600"));
    }

    @Test void preflightDoFluxoWebComCsrfPassa() throws Exception {
        mvc.perform(options("/api/auth/web/login").header(HttpHeaders.ORIGIN, WEB)
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Content-Type, X-XSRF-TOKEN"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, WEB));
    }

    @Test void preflightDeOrigemNegadaE403() throws Exception {
        mvc.perform(options("/api/teste").header(HttpHeaders.ORIGIN, INTRUSA)
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isForbidden());
    }

    @Test void curingaOuOrigemMalFormadaFalhaNoBoot() {
        var auth = LimiteAutenticacaoTest.auth(60, 5);
        for (String invalida : List.of("*", "null", "https://app.jambu.test/", "https://app.jambu.test/api",
                "http://app.jambu.test", "https://*.jambu.test", "app.jambu.test"))
            assertThatIllegalArgumentException().as(invalida)
                    .isThrownBy(() -> SecurityConfig.configuracaoCors(List.of(invalida), auth));
    }

    @Test void semOrigensNenhumaOrigemEPermitida() {
        var cors = SecurityConfig.configuracaoCors(List.of(), LimiteAutenticacaoTest.auth(60, 5));
        assertThat(cors.getAllowedOrigins()).isEmpty();
    }

    @RestController
    static class Rotas {
        @GetMapping("/api/teste") String teste() { return "ok"; }
    }
}
