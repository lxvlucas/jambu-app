package com.jambuapp.api.explorar;

import com.jambuapp.api.seguranca.UsuarioAutenticado;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
public class BuscaController {
    private final BuscaService busca;
    public BuscaController(BuscaService busca) { this.busca = busca; }

    /** Pratos (as meals que os têm), restaurantes e pessoas; o filtro por tipo fica no app. */
    @GetMapping("/api/busca")
    public ResponseEntity<BuscaResponse> buscar(@AuthenticationPrincipal UsuarioAutenticado principal,
            @RequestParam(defaultValue = "") String q) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(busca.buscar(principal.usuarioId(), q));
    }
}
