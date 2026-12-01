package com.jambuapp.api.seguranca;

import com.jambuapp.api.autenticacao.AutenticacaoService;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.password.*;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.*;
import com.jambuapp.api.autenticacao.AuthProperties;
import java.util.LinkedHashSet;
import java.util.List;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.security.config.Customizer;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@EnableConfigurationProperties(CorsProperties.class)
public class SecurityConfig {
    @Bean
    PasswordEncoder passwordEncoder() {
        return new DelegatingPasswordEncoder("pbkdf2", java.util.Map.of("pbkdf2",
                new Pbkdf2PasswordEncoder("", 16, 600000, Pbkdf2PasswordEncoder.SecretKeyFactoryAlgorithm.PBKDF2WithHmacSHA256)));
    }
    /**
     * CORS por allowlist exata: JAMBU_CORS_ORIGENS mais a origem do fluxo web por cookie (JAMBU_AUTH_ORIGEM_WEB),
     * para as duas nunca divergirem. Origem inválida (curinga, caminho, http público) derruba o boot.
     * O app nativo não usa CORS (não é navegador); só o web precisa estar aqui.
     */
    static CorsConfiguration configuracaoCors(List<String> origens, AuthProperties auth) {
        var permitidas = new LinkedHashSet<String>(origens);
        if (auth.origemWeb() != null && !auth.origemWeb().isBlank()) permitidas.add(auth.origemWeb());
        permitidas.forEach(origem -> AuthProperties.validarOrigem(origem, auth.cookieSeguro()));
        var cors = new CorsConfiguration();
        cors.setAllowedOrigins(List.copyOf(permitidas));
        cors.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE"));
        cors.setAllowedHeaders(List.of("Authorization", "Content-Type", "Idempotency-Key", "X-XSRF-TOKEN"));
        cors.setExposedHeaders(List.of("Retry-After"));
        cors.setAllowCredentials(true); // cookie httpOnly do refresh web; seguro porque as origens são exatas
        cors.setMaxAge(3600L);
        return cors;
    }
    @Bean
    CorsConfigurationSource corsConfigurationSource(CorsProperties cors, AuthProperties auth) {
        var fonte = new UrlBasedCorsConfigurationSource();
        fonte.registerCorsConfiguration("/**", configuracaoCors(cors.origens(), auth));
        return fonte;
    }
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, AutenticacaoService service, LimiteAutenticacao limite,
            AuthProperties config) throws Exception {
        var csrf = new CookieCsrfTokenRepository();
        csrf.setCookieCustomizer(c -> c.secure(config.cookieSeguro()).httpOnly(true).sameSite("Strict").path("/api/auth/web"));
        return http
                .cors(Customizer.withDefaults()) // usa o bean corsConfigurationSource; preflight responde antes da autenticação
                .csrf(c -> c.csrfTokenRepository(csrf).requireCsrfProtectionMatcher(req ->
                        req.getServletPath().startsWith("/api/auth/web/")
                        && !java.util.Set.of("GET", "HEAD", "OPTIONS").contains(req.getMethod())))
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(cache -> cache.disable())
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()
                        .requestMatchers("/error").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/cadastro", "/api/auth/login").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/refresh", "/api/auth/logout").permitAll()
                        .requestMatchers("/api/auth/web/**").permitAll()
                        // Decisão 9 (01/12): conteúdo de foto aprovada é público pelo id; o serviço dá 404 ao resto.
                        .requestMatchers(HttpMethod.GET, FiltroSessaoBearer.CONTEUDO_PUBLICO_FOTO).permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((req, res, ex) -> FiltroSessaoBearer.erro(res, 401, "autenticacao_necessaria", "Entre para continuar."))
                        .accessDeniedHandler((req, res, ex) -> FiltroSessaoBearer.erro(res, 403, "acesso_negado", "Operação não permitida.")))
                .addFilterBefore(new FiltroProtecaoAuth(config, limite), CsrfFilter.class)
                .addFilterBefore(new FiltroSessaoBearer(service), UsernamePasswordAuthenticationFilter.class)
                .build();
    }
}
