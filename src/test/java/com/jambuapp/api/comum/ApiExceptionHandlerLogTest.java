package com.jambuapp.api.comum;

import static org.assertj.core.api.Assertions.*;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.read.ListAppender;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.servlet.HandlerMapping;

/** Fronteira: o log que o handler de último recurso escreve. Nenhuma mensagem de exceção pode chegar lá. */
class ApiExceptionHandlerLogTest {
    static final String EMAIL = "pessoa@exemplo.com";
    final ApiExceptionHandler handler = new ApiExceptionHandler();
    final Logger logger = (Logger) LoggerFactory.getLogger(ApiExceptionHandler.class);
    final ListAppender<ILoggingEvent> appender = new ListAppender<>();

    @BeforeEach void capturar() { appender.start(); logger.addAppender(appender); }
    @AfterEach void soltar() { logger.detachAppender(appender); }

    @Test void logNaoTrazMensagemDaExcecaoNemDaCausa() throws Exception {
        var causa = new IllegalStateException("Key (email)=(" + EMAIL + ") already exists");
        var ex = new RuntimeException("falha ao salvar " + EMAIL, causa);

        var resposta = handler.inesperado(ex, requisicao());

        assertThat(resposta.getStatus()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR.value());
        String log = textoDoLog();
        assertThat(log).doesNotContain(EMAIL).doesNotContain("already exists").doesNotContain("falha ao salvar");
        assertThat(log).contains("GET /api/usuarios/{id}")
                .contains("java.lang.RuntimeException").contains("java.lang.IllegalStateException")
                .contains("ApiExceptionHandlerLogTest");
    }

    @Test void causaCiclicaNaoTravaOLog() throws Exception {
        var a = new RuntimeException("a " + EMAIL);
        var b = new IllegalStateException("b " + EMAIL, a);
        a.initCause(b);

        handler.inesperado(a, requisicao());

        assertThat(textoDoLog()).doesNotContain(EMAIL).contains("java.lang.IllegalStateException");
    }

    private static MockHttpServletRequest requisicao() {
        var req = new MockHttpServletRequest("GET", "/api/usuarios/123");
        req.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/api/usuarios/{id}");
        return req;
    }

    /** Linha formatada + stack anexado (se houver), como um appender de arquivo escreveria. */
    private String textoDoLog() {
        List<ILoggingEvent> eventos = appender.list;
        assertThat(eventos).isNotEmpty();
        var texto = new StringBuilder();
        for (var e : eventos) {
            texto.append(e.getFormattedMessage()).append('\n');
            if (e.getThrowableProxy() != null) texto.append(ThrowableProxyUtil.asString(e.getThrowableProxy())).append('\n');
        }
        return texto.toString();
    }
}
