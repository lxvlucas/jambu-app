package com.jambuapp.api.autenticacao;

import org.jspecify.annotations.Nullable;
import java.util.*;
import com.jambuapp.api.comum.*;
import java.time.Instant;
import com.jambuapp.api.usuario.*;

public record SessaoResumoResponse(UUID id, String canal, @Nullable String descricao, Instant criadaEm,
        @Nullable Instant ultimaAtividadeEm, Instant expiraEm, boolean atual) {}
