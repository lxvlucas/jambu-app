package com.jambuapp.api.foto;

import org.jspecify.annotations.Nullable;
import java.time.Instant;
import java.util.*;

public record HistoricoModeracaoItem(
        UUID id,
        OrigemModeracao origem,
        ResultadoModeracao resultado,
        @Nullable String motivo,
        String versaoPolitica,
        @Nullable String provedor,
        @Nullable String versaoModelo,
        @Nullable UUID revisorId,
        Instant criadoEm) {
    public static HistoricoModeracaoItem de(RegistroModeracao r) {
        return new HistoricoModeracaoItem(
                r.getId(),
                r.getOrigem(),
                r.getResultado(),
                r.getMotivo(),
                r.getVersaoPolitica(),
                r.getProvedor(),
                r.getVersaoModelo(),
                r.getRevisorId(),
                r.getCriadoEm());
    }
}
