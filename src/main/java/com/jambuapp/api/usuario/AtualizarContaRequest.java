package com.jambuapp.api.usuario;

import jakarta.validation.constraints.*;

public record AtualizarContaRequest(
        @NotBlank @Pattern(regexp = "[a-zA-Z0-9_]{3,30}") String username,
        @NotBlank @Email @Size(max = 254) String email,
        @NotBlank @Size(max = 60) String nome,
        /** Opcional: ausente ou nula vira vazia. */
        @Size(max = 160) String bio) {}
