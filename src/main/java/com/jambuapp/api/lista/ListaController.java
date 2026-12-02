package com.jambuapp.api.lista;

import java.net.URI;
import java.util.UUID;
import com.jambuapp.api.comum.PaginaResponse;
import com.jambuapp.api.seguranca.UsuarioAutenticado;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** Listas da Eatlist (01/12). O dono é sempre quem está logado; nenhuma rota aceita dono no corpo. */
@RestController
public class ListaController {
    private final ListaService listas;
    public ListaController(ListaService listas) { this.listas = listas; }

    @PostMapping("/api/listas")
    public ResponseEntity<ListaResponse> criar(@AuthenticationPrincipal UsuarioAutenticado principal,
            @RequestHeader("Idempotency-Key") String chave, @Valid @RequestBody ListaRequest request) {
        var lista = listas.criar(principal.usuarioId(), chave, request);
        return ResponseEntity.created(URI.create("/api/listas/" + lista.id())).body(lista);
    }
    @GetMapping("/api/listas/{id}")
    public ListaResponse consultar(@AuthenticationPrincipal UsuarioAutenticado principal, @PathVariable UUID id) {
        return listas.consultar(principal.usuarioId(), id);
    }
    @PostMapping("/api/listas/{id}/itens")
    public ListaResponse adicionar(@AuthenticationPrincipal UsuarioAutenticado principal, @PathVariable UUID id,
            @Valid @RequestBody ItensListaRequest request) {
        return listas.adicionar(principal.usuarioId(), id, request);
    }
    @PutMapping("/api/listas/{id}/salva")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void salvar(@AuthenticationPrincipal UsuarioAutenticado principal, @PathVariable UUID id) {
        listas.salvar(principal.usuarioId(), id);
    }
    @DeleteMapping("/api/listas/{id}/salva")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void tirar(@AuthenticationPrincipal UsuarioAutenticado principal, @PathVariable UUID id) {
        listas.tirar(principal.usuarioId(), id);
    }
    @GetMapping("/api/eu/listas")
    public PaginaResponse<ListaResumoResponse> minhas(@AuthenticationPrincipal UsuarioAutenticado principal,
            @RequestParam(defaultValue = "0") int pagina, @RequestParam(defaultValue = "50") int limite) {
        return listas.minhas(principal.usuarioId(), pagina, limite);
    }
}
