package com.jambuapp.api.meal;

import org.jspecify.annotations.Nullable;
import java.time.*;
import java.util.*;
import com.jambuapp.api.foto.FotoPublicaResponse;
import com.jambuapp.api.usuario.Usuario;

/** avatar: foto de perfil aprovada, ou null (pendente/reprovada nunca aparece). */
public record AutorCard(UUID id, String username, String nome, @Nullable FotoPublicaResponse avatar) {
    static AutorCard de(Usuario u, FotoPublicaResponse avatar) {
        return new AutorCard(u.getId(), u.getUsername(), u.getNome(), avatar);
    }
}
