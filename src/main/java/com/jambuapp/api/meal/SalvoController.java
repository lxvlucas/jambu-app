package com.jambuapp.api.meal;

import java.util.UUID;
import com.jambuapp.api.seguranca.UsuarioAutenticado;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** Posts salvos (01/12). Os salvos de restaurante ficam em restaurante/RestauranteSalvoController. */
@RestController
public class SalvoController {
    private final SalvoService salvos;
    private final ConsultaMealService consultas;
    public SalvoController(SalvoService salvos, ConsultaMealService consultas) {
        this.salvos = salvos;
        this.consultas = consultas;
    }
    @PutMapping("/api/meals/{id}/salvo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void salvar(@AuthenticationPrincipal UsuarioAutenticado principal, @PathVariable UUID id) {
        salvos.salvar(principal.usuarioId(), id);
    }
    @DeleteMapping("/api/meals/{id}/salvo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void tirar(@AuthenticationPrincipal UsuarioAutenticado principal, @PathVariable UUID id) {
        salvos.tirar(principal.usuarioId(), id);
    }
    @GetMapping("/api/eu/salvos/meals")
    public PaginaCursor<MealResponse> meus(@AuthenticationPrincipal UsuarioAutenticado principal,
            @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "20") int limite) {
        return consultas.salvas(principal.usuarioId(), cursor, limite);
    }
}
