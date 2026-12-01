package com.jambuapp.api.restaurante.overture;

import org.jspecify.annotations.Nullable;
import java.util.*;
import com.jambuapp.api.restaurante.*;

public record ImportacaoOvertureItem(String overtureId, String resultado, @Nullable UUID restauranteId) {}
