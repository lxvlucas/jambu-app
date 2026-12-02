package com.jambuapp.api.explorar;

import com.jambuapp.api.seguranca.UsuarioAutenticado;
import org.jspecify.annotations.Nullable;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/**
 * Explorar regional. `lat`/`lon` (os dois ou nenhum) vêm do aparelho só nesta chamada: a API não grava nem loga a
 * localização, e a resposta não vai para cache.
 */
@RestController
public class ExplorarController {
    private final ExplorarService explorar;
    public ExplorarController(ExplorarService explorar) { this.explorar = explorar; }

    @GetMapping("/api/explorar")
    public ResponseEntity<ExplorarResponse> explorar(@AuthenticationPrincipal UsuarioAutenticado principal,
            @RequestParam(required = false) @Nullable Double lat, @RequestParam(required = false) @Nullable Double lon) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(explorar.explorar(principal.usuarioId(), lat, lon));
    }
}
