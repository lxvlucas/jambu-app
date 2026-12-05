package com.jambuapp.api.restaurante.places;

import java.net.URI;
import java.net.http.*;
import java.util.concurrent.*;
import com.jambuapp.api.restaurante.CotaPlacesService;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Uma chamada HTTP às APIs do Google (Places e Geocoding), com as mesmas regras para as duas: nunca dentro de
 * transação, chave só no cabeçalho, cota reservada antes do HTTP, sem redirect, e erros que não vazam o corpo do Google.
 */
final class ChamadaGoogle {
    private final PlacesProperties config;
    private final JsonMapper json;
    private final CotaPlacesService cota;
    private final HttpClient http;

    ChamadaGoogle(PlacesProperties config, JsonMapper json, CotaPlacesService cota) {
        this.config = config;
        this.json = json;
        this.cota = cota;
        this.http = HttpClient.newBuilder().connectTimeout(config.timeout()).followRedirects(HttpClient.Redirect.NEVER).build();
    }

    /** Abre a conexão TLS sem chave (o Google responde 403 e não cobra). */
    CompletableFuture<?> aquecer(URI uri) {
        if (!config.habilitado() || config.apiKey().isBlank()) return CompletableFuture.completedFuture(null);
        var request = HttpRequest.newBuilder(uri).timeout(config.timeout())
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString("{}")).build();
        return http.sendAsync(request, HttpResponse.BodyHandlers.discarding()).exceptionally(ex -> null);
    }

    /** GET quando corpo é null; POST com JSON caso contrário. cobrar=false para SKUs gratuitos (não reserva cota). */
    JsonNode executar(URI uri, String mascara, String corpo, boolean cobrar) {
        if (TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("Chamada ao Google não pode ocorrer dentro de transação de banco.");
        if (!config.habilitado() || config.apiKey().isBlank())
            throw new PlacesException(HttpStatus.SERVICE_UNAVAILABLE, "places_nao_configurado", "Integração de restaurantes não configurada.");
        var request = HttpRequest.newBuilder(uri).timeout(config.timeout())
                .header("X-Goog-Api-Key", config.apiKey()).header("X-Goog-FieldMask", mascara)
                .header("Content-Type", "application/json");
        if (corpo == null) request.GET(); else request.POST(HttpRequest.BodyPublishers.ofString(corpo));
        if (cobrar) cota.reservar();
        var futuro = http.sendAsync(request.build(), HttpResponse.BodyHandlers.ofString());
        HttpResponse<String> resposta;
        try { resposta = futuro.get(config.timeout().toMillis(), TimeUnit.MILLISECONDS); }
        catch (InterruptedException ex) { futuro.cancel(true); Thread.currentThread().interrupt(); throw PlacesException.indisponivel(); }
        catch (TimeoutException ex) { futuro.cancel(true); throw timeout(); }
        catch (ExecutionException ex) {
            if (ex.getCause() instanceof HttpTimeoutException) throw timeout();
            throw PlacesException.indisponivel();
        }
        int status = resposta.statusCode();
        if (status == 404 || status == 400)
            throw new PlacesException(HttpStatus.UNPROCESSABLE_CONTENT, "lugar_invalido", "Lugar ou seleção não reconhecido pelo provedor.");
        if (status == 429 || status >= 500 || status == 401 || status == 403) throw PlacesException.indisponivel();
        if (status != 200) throw PlacesException.respostaInvalida();
        try { return json.readTree(resposta.body()); }
        catch (RuntimeException ex) { throw PlacesException.respostaInvalida(); }
    }

    private static PlacesException timeout() {
        return new PlacesException(HttpStatus.GATEWAY_TIMEOUT, "places_timeout", "O provedor de restaurantes não respondeu a tempo.");
    }
}
