package com.jambuapp.api.comum;

import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

@RestControllerAdvice
public class ApiExceptionHandler {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(ApiExceptionHandler.class);
    @ExceptionHandler(RegraNegocioException.class)
    ResponseEntity<ProblemDetail> negocio(RegraNegocioException ex) {
        var resposta = ResponseEntity.status(ex.getStatus());
        if (ex.getRetryAfterSegundos() != null) resposta.header(HttpHeaders.RETRY_AFTER, ex.getRetryAfterSegundos().toString());
        return resposta.body(problema(ex.getStatus(), ex.getCodigo(), ex.getMessage()));
    }
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ProblemDetail uploadExcedido(MaxUploadSizeExceededException ex) {
        return problema(HttpStatus.BAD_REQUEST, "dados_invalidos", "O arquivo excede o limite de 8 MiB.");
    }
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail validacao(MethodArgumentNotValidException ex) {
        var erro = problema(HttpStatus.BAD_REQUEST, "dados_invalidos", "Confira os campos informados.");
        List<CampoInvalido> campos = ex.getBindingResult().getFieldErrors().stream()
                .map(e -> new CampoInvalido(e.getField(), e.getDefaultMessage())).toList();
        erro.setProperty("campos", campos);
        return erro;
    }
    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            MissingRequestHeaderException.class, MissingServletRequestParameterException.class,
            MissingServletRequestPartException.class, MultipartException.class})
    ProblemDetail formato(Exception ex) {
        return problema(HttpStatus.BAD_REQUEST, "requisicao_invalida", "JSON, parâmetro ou cabeçalho inválido/ausente.");
    }
    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail integridade(DataIntegrityViolationException ex) {
        return problema(HttpStatus.CONFLICT, "conflito", "Os dados conflitam com um registro ou uma restrição existente.");
    }
    @ExceptionHandler(OptimisticLockingFailureException.class)
    ProblemDetail versao(OptimisticLockingFailureException ex) {
        return problema(HttpStatus.CONFLICT, "versao_desatualizada", "O registro mudou. Recarregue antes de editar.");
    }
    /**
     * Último recurso: sem isto, a exceção ia para /error. Nunca devolve a mensagem da exceção.
     * Exceções de segurança voltam ao Spring Security (401/403 corretos); as do Spring MVC
     * (404, 405, 415...) mantêm o status delas com texto genérico.
     */
    @ExceptionHandler(Exception.class)
    ProblemDetail inesperado(Exception ex, jakarta.servlet.http.HttpServletRequest req) throws Exception {
        if (ex instanceof org.springframework.security.access.AccessDeniedException
                || ex instanceof org.springframework.security.core.AuthenticationException) throw ex;
        if (ex instanceof org.springframework.web.ErrorResponse resposta) {
            var status = HttpStatus.resolve(resposta.getStatusCode().value());
            if (status != null && status.is4xxClientError())
                return problema(status, "requisicao_invalida", "Requisição não suportada.");
        }
        // Método + rota mapeada (padrão, sem ids nem query string). O Throwable NÃO vai ao logger: a mensagem
        // dele (e das causas) pode trazer dados do usuário, ex.: "Key (email)=(...) already exists" do PostgreSQL.
        Object rota = req.getAttribute(org.springframework.web.servlet.HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        log.error("Erro inesperado em {} {}{}", req.getMethod(), rota != null ? rota : "(rota não mapeada)", rastroSemMensagens(ex));
        return problema(HttpStatus.INTERNAL_SERVER_ERROR, "erro_interno", "Erro inesperado. Tente novamente.");
    }
    private static final int MAX_CAUSAS = 10;
    /** Só classes da cadeia de causas e as frames do próprio código; nunca getMessage()/toString(). */
    static String rastroSemMensagens(Throwable ex) {
        var texto = new StringBuilder();
        var vistas = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Throwable, Boolean>());
        for (Throwable t = ex; t != null && vistas.add(t) && vistas.size() <= MAX_CAUSAS; t = t.getCause()) {
            texto.append(t == ex ? "\n" : "\nCausado por: ").append(t.getClass().getName());
            for (StackTraceElement frame : t.getStackTrace())
                if (frame.getClassName().startsWith("com.jambuapp.")) texto.append("\n\tat ").append(frame);
        }
        return texto.toString();
    }
    public static ProblemDetail problema(HttpStatus status, String codigo, String mensagem) {
        var erro = ProblemDetail.forStatusAndDetail(status, mensagem);
        erro.setProperty("codigo", codigo);
        return erro;
    }
    record CampoInvalido(String campo, String mensagem) {}
}
