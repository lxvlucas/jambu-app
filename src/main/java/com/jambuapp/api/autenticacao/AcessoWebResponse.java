package com.jambuapp.api.autenticacao;

import java.time.*;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

public record AcessoWebResponse(String token, Instant expiraEm, UUID sessaoId, Instant expiraSessaoEm) {}
