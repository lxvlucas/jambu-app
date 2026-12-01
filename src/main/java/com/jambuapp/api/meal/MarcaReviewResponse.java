package com.jambuapp.api.meal;

import java.util.UUID;
import org.jspecify.annotations.Nullable;
import com.fasterxml.jackson.annotation.JsonInclude;

/** Resposta: url só no link, dishId só na marca de prato (os ausentes ficam fora do JSON). */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record MarcaReviewResponse(TipoMarcaReview type, int start, int end, @Nullable String url, @Nullable UUID dishId) {}
