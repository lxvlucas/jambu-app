package com.jambuapp.api.meal;

import org.jspecify.annotations.Nullable;
import java.util.List;

public record PaginaCursor<T>(List<T> itens, @Nullable String proximoCursor) {}
