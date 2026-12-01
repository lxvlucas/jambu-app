package com.jambuapp.api.meal;

import org.jspecify.annotations.Nullable;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import com.jambuapp.api.foto.FotoPublicaResponse;

/** preco nulo quando não informado (T15); foto nula enquanto não aprovada (ou em post antigo sem foto para o prato). */
public record DishResponse(UUID id, String nome, BigDecimal nota, @Nullable BigDecimal preco,
        @Nullable FotoPublicaResponse foto) {}
