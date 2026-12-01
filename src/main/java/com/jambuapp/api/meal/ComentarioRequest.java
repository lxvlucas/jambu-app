package com.jambuapp.api.meal;

import com.jambuapp.api.comum.*;
import jakarta.validation.constraints.*;

public record ComentarioRequest(@NotBlank @Size(max = 1000) String texto) {}
