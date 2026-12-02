package com.jambuapp.api.explorar;

import java.util.UUID;
import com.jambuapp.api.foto.FotoPublicaResponse;
import org.jspecify.annotations.Nullable;

/** Pessoa para seguir no Explorar: quem mais publicou na região. `avatar`: foto de perfil aprovada ou null. */
public record PessoaSugerida(UUID id, String username, String nome, @Nullable FotoPublicaResponse avatar,
        long quantidadeMeals) {}
