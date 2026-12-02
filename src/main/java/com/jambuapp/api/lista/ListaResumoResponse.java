package com.jambuapp.api.lista;

import java.util.List;
import java.util.UUID;
import com.jambuapp.api.foto.FotoPublicaResponse;
import com.jambuapp.api.usuario.UsuarioResumoResponse;
import org.jspecify.annotations.Nullable;

/**
 * Linha da Eatlist: contagens (só posts ativos) e até 4 fotos dos primeiros itens, para a capa em grade que o app
 * monta (domain/lists.ts) quando a lista não tem `capa` própria (1:1, aprovada).
 */
public record ListaResumoResponse(UUID id, String titulo, String descricao, UsuarioResumoResponse dono, boolean minha,
        @Nullable FotoPublicaResponse capa, long quantidadeMeals, long quantidadeRestaurantes, List<FotoPublicaResponse> fotos) {}
