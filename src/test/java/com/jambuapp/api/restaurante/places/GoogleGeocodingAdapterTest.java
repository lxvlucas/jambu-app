package com.jambuapp.api.restaurante.places;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.jambuapp.api.restaurante.CotaPlacesService;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.*;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

class GoogleGeocodingAdapterTest {
    private static final String LITORANEA = """
            {"results":[
              {"formattedAddress":"Av. Litorânea, 8 - Quintas do Calhau, São Luís - MA, 65071-377, Brasil",
               "types":["street_address"],
               "addressComponents":[
                 {"longText":"8","shortText":"8","types":["street_number"]},
                 {"longText":"Avenida Litorânea","shortText":"Av. Litorânea","types":["route"]},
                 {"longText":"Quintas do Calhau","shortText":"Quintas do Calhau","types":["sublocality_level_1","sublocality","political"]},
                 {"longText":"São Luís","shortText":"São Luís","types":["administrative_area_level_2","political"]}]},
              {"types":["sublocality"],"addressComponents":[
                 {"longText":"Quintas do Calhau","shortText":"Quintas do Calhau","types":["sublocality_level_1"]}]}]}
            """;
    HttpServer servidor;
    ExecutorService executor;
    JsonMapper json = JsonMapper.builder().build();
    volatile int status;
    volatile String resposta;
    volatile String metodo;
    volatile URI uri;
    volatile String chave;
    volatile String mascara;
    CotaPlacesService cota = mock(CotaPlacesService.class);
    GoogleGeocodingAdapter adapter;

    @BeforeEach
    void iniciar() throws Exception {
        status = 200;
        resposta = LITORANEA;
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        executor = Executors.newCachedThreadPool();
        servidor.setExecutor(executor);
        servidor.createContext("/", exchange -> {
            metodo = exchange.getRequestMethod();
            uri = exchange.getRequestURI();
            chave = exchange.getRequestHeaders().getFirst("X-Goog-Api-Key");
            mascara = exchange.getRequestHeaders().getFirst("X-Goog-FieldMask");
            byte[] bytes = resposta.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        servidor.start();
        adapter = new GoogleGeocodingAdapter(places(true, "chave-ficticia"), geocoding(), json, cota);
    }
    @AfterEach
    void encerrar() {
        servidor.stop(0);
        executor.shutdownNow();
    }

    @Test void enderecoCurtoDoPrimeiroResultadoComRua() {
        assertThat(adapter.endereco(-2.4931, -44.2468)).isEqualTo(new EnderecoCurto("Av. Litorânea, 8", "Quintas do Calhau, São Luís"));
        assertThat(metodo).isEqualTo("GET");
        assertThat(uri.getPath()).isEqualTo("/v4/geocode/location/-2.4931,-44.2468");
        assertThat(uri.getQuery()).contains("languageCode=pt-BR").contains("regionCode=BR").doesNotContain("key=");
        assertThat(chave).isEqualTo("chave-ficticia");
        // Só o que vira o texto curto: nada de placeId, location ou formattedAddress (não guardamos dado do Google).
        assertThat(mascara).isEqualTo(GoogleGeocodingAdapter.MASCARA).doesNotContain("*", "location", "placeId");
        verify(cota).reservar();
    }
    @Test void coordenadaSaiComPontoDecimalESeisCasas() {
        adapter.endereco(-2.49314159, -44.2468);
        assertThat(uri.getPath()).isEqualTo("/v4/geocode/location/-2.493142,-44.2468");
    }
    @Test void semResultadoUtilNaoHaEndereco() {
        resposta = "{}";
        assertThat(adapter.endereco(-2.4931, -44.2468)).isNull();
        resposta = "{\"results\":[{\"types\":[\"plus_code\"],\"addressComponents\":[{\"longText\":\"São Luís\",\"types\":[\"locality\"]}]}]}";
        assertThat(adapter.endereco(-2.4931, -44.2468)).isNull();
    }
    @Test void falhaDoGoogleViraIndisponivelSemVazarDetalhe() {
        status = 403;
        resposta = "{\"error\":{\"message\":\"API key not authorized for this API\"}}";
        assertThatThrownBy(() -> adapter.endereco(-2.4931, -44.2468)).isInstanceOf(PlacesException.class)
                .hasMessageNotContaining("API key").extracting("codigo").isEqualTo("places_indisponivel");
        status = 200;
        resposta = "não é json";
        assertThatThrownBy(() -> adapter.endereco(-2.4931, -44.2468)).isInstanceOf(PlacesException.class)
                .extracting("codigo").isEqualTo("places_resposta_invalida");
    }
    @Test void desligadoNaoChamaNemGastaCota() {
        var desligado = new GoogleGeocodingAdapter(places(false, "chave-ficticia"), geocoding(), json, cota);
        assertThatThrownBy(() -> desligado.endereco(-2.4931, -44.2468)).isInstanceOf(PlacesException.class)
                .extracting("codigo").isEqualTo("places_nao_configurado");
        assertThat(metodo).isNull();
        verify(cota, never()).reservar();
    }
    @Test void naoChamaDentroDeTransacao() {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            assertThatThrownBy(() -> adapter.endereco(-2.4931, -44.2468)).isInstanceOf(IllegalStateException.class);
        } finally { TransactionSynchronizationManager.setActualTransactionActive(false); }
        assertThat(metodo).isNull();
    }
    @Test void urlSoDoGoogleOuDoSimuladorLocal() {
        assertThatCode(() -> new GeocodingProperties(URI.create("https://geocode.googleapis.com/v4/"))).doesNotThrowAnyException();
        assertThatThrownBy(() -> new GeocodingProperties(URI.create("https://exemplo.test/v4/"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new GeocodingProperties(URI.create("http://geocode.googleapis.com/v4/"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new GeocodingProperties(URI.create("https://geocode.googleapis.com/v3/"))).isInstanceOf(IllegalArgumentException.class);
    }

    private PlacesProperties places(boolean habilitado, String chave) {
        return new PlacesProperties(habilitado, chave, URI.create("https://places.googleapis.com/v1/"), Duration.ofSeconds(2), Set.of("restaurant"));
    }
    private GeocodingProperties geocoding() {
        return new GeocodingProperties(URI.create("http://127.0.0.1:" + servidor.getAddress().getPort() + "/v4/"));
    }
}
