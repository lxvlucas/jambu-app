package com.jambuapp.api.autenticacao;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("jambu.auth")
public record AuthProperties(Duration duracaoAcesso, Duration inatividade, Duration limiteAbsoluto,
        Duration janelaRepeticao, Duration autenticacaoRecente, String chaveRepeticao,
        String origemWeb, boolean cookieSeguro, int limiteRefreshMinuto, int limiteReautenticacaoMinuto) {
    public AuthProperties {
        for (Duration prazo : new Duration[]{duracaoAcesso, inatividade, limiteAbsoluto, janelaRepeticao, autenticacaoRecente})
            if (prazo == null || prazo.isNegative() || prazo.isZero()) throw new IllegalArgumentException("Prazo de autenticação inválido.");
        if (duracaoAcesso.compareTo(inatividade) > 0 || inatividade.compareTo(limiteAbsoluto) > 0
                || janelaRepeticao.compareTo(Duration.ofSeconds(60)) > 0)
            throw new IllegalArgumentException("Limites de autenticação inconsistentes.");
        if (limiteRefreshMinuto < 1 || limiteReautenticacaoMinuto < 1)
            throw new IllegalArgumentException("Limites de tentativas devem ser positivos.");
        if (origemWeb != null && !origemWeb.isBlank()) validarOrigem(origemWeb, cookieSeguro);
    }
    /**
     * Origem de navegador exata: https://host[:porta], sem caminho, curinga, userinfo, query ou fragmento.
     * http só para localhost/127.0.0.1 em desenvolvimento (cookie não seguro).
     */
    public static void validarOrigem(String origem, boolean cookieSeguro) {
        var uri = java.net.URI.create(origem);
        String esquema = uri.getScheme(), host = uri.getHost();
        boolean https = "https".equals(esquema);
        boolean httpLocal = !cookieSeguro && "http".equals(esquema) && ("localhost".equals(host) || "127.0.0.1".equals(host));
        if (host == null || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null
                || (uri.getRawPath() != null && !uri.getRawPath().isEmpty()) || !(https || httpLocal))
            throw new IllegalArgumentException("Origem inválida; use HTTPS, sem caminho.");
    }
}
