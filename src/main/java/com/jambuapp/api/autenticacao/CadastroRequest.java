package com.jambuapp.api.autenticacao;

import jakarta.validation.constraints.*;

public record CadastroRequest(
        @NotBlank @Pattern(regexp = "[a-zA-Z0-9_]{3,30}") String username,
        @NotBlank @Email @Size(max = 254) String email,
        @NotBlank @Size(max = 60) String nome,
        @NotBlank @Size(min = 12, max = 128) String senha) {}
