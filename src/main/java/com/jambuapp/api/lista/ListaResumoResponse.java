package com.jambuapp.api.lista;

import java.util.List;
import java.util.UUID;
import com.jambuapp.api.foto.FotoPublicaResponse;
import com.jambuapp.api.usuario.UsuarioResumoResponse;

/**
 * Linha da Eatlist: contagens (só posts ativos) e até 4 fotos dos primeiros itens, para a capa em grade que o app
 * monta (domain/lists.ts).
 */
public record ListaResumoResponse(UUID id, String titulo, String descricao, UsuarioResumoResponse dono, boolean minha,
        long quantidadeMeals, long quantidadeRestaurantes, List<FotoPublicaResponse> fotos) {}
