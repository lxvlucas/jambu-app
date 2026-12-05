package com.jambuapp.api.restaurante;

import java.util.UUID;
import jakarta.validation.constraints.*;

/** No corpo, e não na URL, para o que a pessoa digitou não ficar em logs de acesso. */
public record SugestoesEnderecoRequest(@NotBlank @Size(min = 3, max = 100) String termo, @NotNull UUID tokenSessao) {}
