package com.jambuapp.api.meal;

import java.math.BigDecimal;
import java.util.UUID;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.*;

/**
 * preco é opcional (T15). fotoId (V21): a foto do prato, enviada antes por POST /api/fotos; obrigatória e diferente
 * em cada prato. comeriaNovamente saiu do contrato (decisão 2, 01/12): a UI usa só o User's Choice.
 * Nulos ficam fora do JSON para que o hash de idempotência não dependa de campos opcionais ausentes.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record DishRequest(UUID id, @NotBlank @Size(max = 150) String nome, @NotNull BigDecimal nota,
        @PositiveOrZero @Digits(integer = 6, fraction = 2) BigDecimal preco, @NotNull UUID fotoId) {
    public DishRequest(UUID id, String nome, BigDecimal nota, UUID fotoId) {
        this(id, nome, nota, null, fotoId);
    }
}
