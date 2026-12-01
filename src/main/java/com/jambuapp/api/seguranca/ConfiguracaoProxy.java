package com.jambuapp.api.seguranca;

import java.util.Locale;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * IP do cliente atrás de proxy. Só duas estratégias são aceitas:
 * - none (padrão): ignora X-Forwarded-*; getRemoteAddr() é quem abriu a conexão.
 * - native: RemoteIpValve do Tomcat; só aceita X-Forwarded-For vindo de server.tomcat.remoteip.internal-proxies
 *   (padrão: faixas privadas) e pega o IP mais à direita que não é proxy, o que impede o cliente de forjar.
 * "framework" usa o ForwardedHeaderFilter, que confia no cabeçalho de qualquer origem: proibido.
 */
@Configuration
public class ConfiguracaoProxy {
    public ConfiguracaoProxy(Environment env) {
        String estrategia = env.getProperty("server.forward-headers-strategy", "none").strip().toLowerCase(Locale.ROOT);
        if (!estrategia.equals("none") && !estrategia.equals("native"))
            throw new IllegalStateException("JAMBU_FORWARD_HEADERS aceita apenas none ou native.");
    }
}
