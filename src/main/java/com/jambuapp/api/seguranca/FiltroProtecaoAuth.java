package com.jambuapp.api.seguranca;

import java.io.IOException;
import com.jambuapp.api.autenticacao.AuthProperties;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.web.filter.OncePerRequestFilter;

public class FiltroProtecaoAuth extends OncePerRequestFilter {
    private final AuthProperties config;
    private final LimiteAutenticacao limite;
    public FiltroProtecaoAuth(AuthProperties config, LimiteAutenticacao limite) {
        this.config = config; this.limite = limite;
    }
    @Override protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String caminho = req.getServletPath();
        boolean web = caminho.startsWith("/api/auth/web/");
        if (web) {
            if (config.origemWeb() == null || config.origemWeb().isBlank()) {
                FiltroSessaoBearer.erro(res, 503, "web_nao_configurada", "Acesso web ainda não configurado."); return;
            }
            if (!req.getMethod().equals("GET") && !config.origemWeb().equals(req.getHeader("Origin"))) {
                FiltroSessaoBearer.erro(res, 403, "origem_negada", "Origem não permitida."); return;
            }
            res.setHeader("Cache-Control", "no-store");
        }
        boolean post = req.getMethod().equals("POST");
        boolean tentativaLogin = post && (caminho.equals("/api/auth/login") || caminho.equals("/api/auth/cadastro") || caminho.equals("/api/auth/web/login"));
        boolean refresh = post && (caminho.equals("/api/auth/refresh") || caminho.equals("/api/auth/web/refresh")
                || caminho.equals("/api/auth/logout") || caminho.equals("/api/auth/web/logout"));
        boolean reautenticar = post && caminho.equals("/api/auth/reautenticar");
        // getRemoteAddr() já é o IP do cliente quando o RemoteIpValve está ligado atrás de proxy confiável.
        String ip = req.getRemoteAddr();
        boolean permitido = true;
        if (tentativaLogin) permitido = limite.permitirIp(ip);
        if (refresh) permitido = limite.permitirRefresh(ip);
        if (reautenticar) permitido = limite.permitirReautenticacao(ip);
        if (!permitido) {
            res.setHeader("Retry-After", "60");
            FiltroSessaoBearer.erro(res, 429, "limite_autenticacao", "Muitas tentativas. Aguarde um minuto."); return;
        }
        chain.doFilter(req, res);
    }
}
