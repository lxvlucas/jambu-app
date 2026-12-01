package com.jambuapp.api.foto;

import java.util.UUID;

/** largura/altura em pixels: o app reserva o espaço da foto (proporção) antes de baixá-la. */
public record FotoPublicaResponse(UUID id, String url, String urlMiniatura, int largura, int altura) {
    public static FotoPublicaResponse de(Foto foto) {
        if (foto == null || !foto.estaAprovada()) return null;
        return new FotoPublicaResponse(
                foto.getId(),
                "/api/fotos/" + foto.getId() + "/conteudo",
                "/api/fotos/" + foto.getId() + "/miniatura",
                foto.getLargura(),
                foto.getAltura());
    }
}
