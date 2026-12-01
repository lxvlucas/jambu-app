package com.jambuapp.api.autenticacao;

import java.time.*;
import java.util.*;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

public record OperacaoWebRequest(@NotNull UUID operacaoId) {}
