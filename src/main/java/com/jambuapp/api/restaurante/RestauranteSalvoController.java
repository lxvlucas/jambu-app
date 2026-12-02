package com.jambuapp.api.restaurante;

import java.util.UUID;
import com.jambuapp.api.meal.PaginaCursor;
import com.jambuapp.api.seguranca.UsuarioAutenticado;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** Restaurantes salvos (01/12). */
@RestController
public class RestauranteSalvoController {
    private final RestauranteSalvoService salvos;
    public RestauranteSalvoController(RestauranteSalvoService salvos) { this.salvos = salvos; }
    @PutMapping("/api/restaurantes/{id}/salvo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void salvar(@AuthenticationPrincipal UsuarioAutenticado principal, @PathVariable UUID id) {
        salvos.salvar(principal.usuarioId(), id);
    }
    @DeleteMapping("/api/restaurantes/{id}/salvo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void tirar(@AuthenticationPrincipal UsuarioAutenticado principal, @PathVariable UUID id) {
        salvos.tirar(principal.usuarioId(), id);
    }
    @GetMapping("/api/eu/salvos/restaurantes")
    public PaginaCursor<RestauranteSalvoResponse> meus(@AuthenticationPrincipal UsuarioAutenticado principal,
            @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "20") int limite) {
        return salvos.listar(principal.usuarioId(), cursor, limite);
    }
}
