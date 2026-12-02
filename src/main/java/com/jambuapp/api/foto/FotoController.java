package com.jambuapp.api.foto;

import java.net.URI;
import java.util.UUID;
import com.jambuapp.api.seguranca.UsuarioAutenticado;
import jakarta.validation.Valid;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
public class FotoController {
    private final FotoService fotos;
    private final FotoProperties config;

    public FotoController(FotoService fotos, FotoProperties config) {
        this.fotos = fotos;
        this.config = config;
    }

    @PostMapping(value = "/api/usuarios/me/foto", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<FotoResponse> enviarPerfil(@AuthenticationPrincipal UsuarioAutenticado principal,
            @RequestParam("arquivo") MultipartFile arquivo) {
        var resposta = fotos.enviarPerfil(principal.usuarioId(), arquivo);
        return ResponseEntity.created(URI.create("/api/fotos/" + resposta.id()))
                .cacheControl(CacheControl.noStore())
                .body(resposta);
    }

    /** Capa própria da lista (01/12): foto 1:1; só a dona (403 para outra pessoa). */
    @PostMapping(value = "/api/listas/{listaId}/capa", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<FotoResponse> enviarCapaLista(@AuthenticationPrincipal UsuarioAutenticado principal,
            @PathVariable UUID listaId, @RequestParam("arquivo") MultipartFile arquivo) {
        var resposta = fotos.enviarCapaLista(principal.usuarioId(), listaId, arquivo);
        return ResponseEntity.created(URI.create("/api/fotos/" + resposta.id()))
                .cacheControl(CacheControl.noStore())
                .body(resposta);
    }

    /** T16: foto do post, enviada quando a pessoa toca em Publicar; vai na Meal pelo `id` em `fotoIds`. */
    @PostMapping(value = "/api/fotos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<FotoResponse> enviarSolta(@AuthenticationPrincipal UsuarioAutenticado principal,
            @RequestParam("arquivo") MultipartFile arquivo) {
        var resposta = fotos.enviarSolta(principal.usuarioId(), arquivo);
        return ResponseEntity.created(URI.create("/api/fotos/" + resposta.id()))
                .cacheControl(CacheControl.noStore())
                .body(resposta);
    }

    @DeleteMapping("/api/usuarios/me/foto")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removerPerfilAtual(@AuthenticationPrincipal UsuarioAutenticado principal) {
        fotos.removerFotoPerfilAtual(principal.usuarioId());
    }

    @GetMapping("/api/fotos/{fotoId}")
    public ResponseEntity<FotoResponse> consultarStatus(@AuthenticationPrincipal UsuarioAutenticado principal,
            @PathVariable UUID fotoId) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(fotos.consultarStatus(principal.usuarioId(), fotoId));
    }

    @GetMapping("/api/fotos/{fotoId}/conteudo")
    public ResponseEntity<byte[]> obterConteudo(@PathVariable UUID fotoId) {
        return respostaImagemPublica(fotos.obterConteudoAprovado(fotoId, false));
    }

    @GetMapping("/api/fotos/{fotoId}/miniatura")
    public ResponseEntity<byte[]> obterMiniatura(@PathVariable UUID fotoId) {
        return respostaImagemPublica(fotos.obterConteudoAprovado(fotoId, true));
    }

    @PostMapping("/api/fotos/{fotoId}/contestacao")
    public ResponseEntity<FotoResponse> contestar(@AuthenticationPrincipal UsuarioAutenticado principal,
            @PathVariable UUID fotoId, @Valid @RequestBody ContestacaoFotoRequest request) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(fotos.contestar(principal.usuarioId(), fotoId, request.motivo()));
    }

    @DeleteMapping("/api/fotos/{fotoId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remover(@AuthenticationPrincipal UsuarioAutenticado principal, @PathVariable UUID fotoId) {
        fotos.remover(principal.usuarioId(), fotoId);
    }

    /** Foto aprovada (decisão 9): pública e em cache por jambu.fotos.cache-publico. */
    private ResponseEntity<byte[]> respostaImagemPublica(byte[] bytes) {
        return respostaImagem(bytes, CacheControl.maxAge(config.cachePublico()).cachePublic());
    }

    /** Imagem que só o moderador vê: nunca em cache. */
    static ResponseEntity<byte[]> respostaImagem(byte[] bytes) {
        return respostaImagem(bytes, CacheControl.noStore());
    }

    private static ResponseEntity<byte[]> respostaImagem(byte[] bytes, CacheControl cache) {
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_JPEG)
                .contentLength(bytes.length)
                .cacheControl(cache)
                .header("X-Content-Type-Options", "nosniff")
                .body(bytes);
    }
}
