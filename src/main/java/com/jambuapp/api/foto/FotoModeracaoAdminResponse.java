package com.jambuapp.api.foto;

import org.jspecify.annotations.Nullable;
import java.time.Instant;
import java.util.*;

public record FotoModeracaoAdminResponse(
        UUID id,
        UUID autorId,
        String autorUsername,
        String tipo,
        StatusModeracaoFoto status,
        boolean atual,
        String hashConteudo,
        int largura,
        int altura,
        Instant criadaEm,
        @Nullable Instant atualizadaEm,
        List<HistoricoModeracaoItem> historico) {

    public static FotoModeracaoAdminResponse de(Foto foto, List<RegistroModeracao> registros) {
        String tipo = switch (foto) {
            case FotoPerfil ignored -> "PERFIL";
            case FotoLista ignored -> "LISTA";
            default -> "DISH";
        };
        return new FotoModeracaoAdminResponse(
                foto.getId(),
                foto.getAutor().getId(),
                foto.getAutor().getUsername(),
                tipo,
                foto.getStatus(),
                foto.isAtual(),
                foto.getHashConteudo(),
                foto.getLargura(),
                foto.getAltura(),
                foto.getCriadaEm(),
                foto.getAtualizadaEm(),
                registros.stream().map(HistoricoModeracaoItem::de).toList());
    }

}
