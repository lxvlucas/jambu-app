package com.jambuapp.api.meal;

import java.util.UUID;
import com.jambuapp.api.comum.*;
import com.jambuapp.api.usuario.UsuarioResumoResponse;
import jakarta.validation.constraints.*;

public record ComentarioResponse(UUID id, UsuarioResumoResponse autor, String texto, java.time.Instant criadoEm) {}
