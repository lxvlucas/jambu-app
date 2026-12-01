package com.jambuapp.api.usuario;

import org.jspecify.annotations.Nullable;
import java.util.UUID;
import com.jambuapp.api.foto.FotoPublicaResponse;

public record PerfilResponse(UUID id, String username, String nome, String bio, long seguidores, long seguindo,
        long quantidadeMeals, @Nullable FotoPublicaResponse foto) {}
