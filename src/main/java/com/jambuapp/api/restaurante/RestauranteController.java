package com.jambuapp.api.restaurante;

import java.util.UUID;
import com.jambuapp.api.meal.*;
import com.jambuapp.api.seguranca.UsuarioAutenticado;
import jakarta.validation.Valid;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/restaurantes")
public class RestauranteController {
    private final RestauranteService restaurantes;
    private final CadastroRestauranteService cadastros;
    private final ConsultaMealService meals;
    private final BuscaEnderecoService enderecos;
    public RestauranteController(RestauranteService restaurantes, CadastroRestauranteService cadastros, ConsultaMealService meals,
            BuscaEnderecoService enderecos) {
        this.restaurantes = restaurantes; this.cadastros = cadastros; this.meals = meals; this.enderecos = enderecos;
    }
    @GetMapping
    public ResponseEntity<SugestoesRestaurantesResponse> buscar(
            @AuthenticationPrincipal UsuarioAutenticado principal, @RequestParam String termo,
            @RequestParam(required = false) UUID tokenSessao, @RequestParam(defaultValue = "false") boolean ampliar) {
        return semCache(restaurantes.buscar(termo, tokenSessao, ampliar, principal.usuarioId()));
    }
    @PostMapping("/cadastros")
    public ResponseEntity<CadastroRestauranteResponse> cadastrar(@AuthenticationPrincipal UsuarioAutenticado principal,
            @RequestHeader("Idempotency-Key") String chave, @Valid @RequestBody CadastroRestauranteRequest request) {
        return semCache(cadastros.cadastrar(principal.usuarioId(), chave, request));
    }
    @PostMapping("/proximos")
    public ResponseEntity<RestaurantesProximosResponse> proximos(@Valid @RequestBody RestaurantesProximosRequest request) {
        return semCache(restaurantes.proximos(request.latitude(), request.longitude()));
    }
    /** Endereço curto do ponto confirmado no mapa, só para exibir (Google Maps). */
    @PostMapping("/enderecos")
    public ResponseEntity<EnderecoPontoResponse> endereco(@AuthenticationPrincipal UsuarioAutenticado principal,
            @Valid @RequestBody EnderecoPontoRequest request) {
        return semCache(restaurantes.enderecoDoPonto(principal.usuarioId(), request.latitude(), request.longitude()));
    }
    /** Sugestões de endereço para mover o mapa do "Onde fica?" (Google Maps, só exibidas). */
    @PostMapping("/enderecos/sugestoes")
    public ResponseEntity<SugestoesEnderecoResponse> sugestoesEndereco(@AuthenticationPrincipal UsuarioAutenticado principal,
            @Valid @RequestBody SugestoesEnderecoRequest request) {
        return semCache(enderecos.sugerir(principal.usuarioId(), request.termo(), request.tokenSessao()));
    }
    /** Ponto do endereço escolhido, só para mover a câmera. */
    @PostMapping("/enderecos/locais")
    public ResponseEntity<LocalEnderecoResponse> localEndereco(@AuthenticationPrincipal UsuarioAutenticado principal,
            @Valid @RequestBody LocalEnderecoRequest request) {
        return semCache(enderecos.localizar(principal.usuarioId(), request.googlePlaceId(), request.tokenSessao()));
    }
    @PostMapping("/selecoes")
    public ResponseEntity<RestauranteResponse> selecionar(@Valid @RequestBody SelecionarRestauranteRequest request) {
        return semCache(restaurantes.selecionar(request));
    }
    @GetMapping("/{id}")
    public ResponseEntity<RestauranteResponse> consultar(@AuthenticationPrincipal UsuarioAutenticado principal, @PathVariable UUID id) {
        return semCache(restaurantes.consultar(id, principal.usuarioId()));
    }
    @GetMapping("/{id}/meals")
    public PaginaCursor<MealResponse> meals(@AuthenticationPrincipal UsuarioAutenticado principal, @PathVariable UUID id, @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") int limite, @RequestParam(defaultValue = "RECENTES") OrdemMeals ordem) {
        restaurantes.exigirExistente(id);
        return meals.doRestaurante(principal.usuarioId(), id, ordem, cursor, limite);
    }
    private static <T> ResponseEntity<T> semCache(T resposta) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(resposta);
    }
}
