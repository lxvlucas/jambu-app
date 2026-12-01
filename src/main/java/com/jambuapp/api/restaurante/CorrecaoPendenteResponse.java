package com.jambuapp.api.restaurante;

import org.jspecify.annotations.Nullable;
import java.util.UUID;
import com.jambuapp.api.comum.*;
import org.springframework.data.domain.*;

public record CorrecaoPendenteResponse(UUID id, UUID restauranteId, String nomeAtual, long versaoRestaurante,
        @Nullable String nomeSugerido, @Nullable String observacao, UUID usuarioId, java.time.Instant criadoEm) {}
