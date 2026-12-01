package com.jambuapp.api.meal;

import java.net.URI;
import java.time.Clock;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.*;
import com.jambuapp.api.comum.*;
import com.jambuapp.api.foto.*;
import com.jambuapp.api.usuario.*;
import com.jambuapp.api.restaurante.*;
import com.jambuapp.api.seguimento.SeguimentoRepository;
import jakarta.validation.Validator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

@Service
public class MealService {
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
    private final UsuarioRepository usuarios;
    private final RestauranteRepository restaurantes;
    private final MealRepository meals;
    private final ConsultaMealService consultas;
    private final MontadorCardMeal cards;
    private final PublicacaoIdempotenteRepository idempotencias;
    private final SeguimentoRepository seguimentos;
    private final FotoTransacionalService fotoTransacional;
    private final FotoService fotoService;
    private final JambuProperties config;
    private final Clock clock;
    private final JsonMapper json;
    private final Validator validator;
    public MealService(UsuarioRepository usuarios, RestauranteRepository restaurantes, MealRepository meals,
            ConsultaMealService consultas, MontadorCardMeal cards, PublicacaoIdempotenteRepository idempotencias, SeguimentoRepository seguimentos,
            FotoTransacionalService fotoTransacional, FotoService fotoService,
            JambuProperties config, Clock clock, JsonMapper json, Validator validator) {
        this.usuarios = usuarios;
        this.restaurantes = restaurantes;
        this.meals = meals;
        this.consultas = consultas;
        this.cards = cards;
        this.idempotencias = idempotencias;
        this.seguimentos = seguimentos;
        this.fotoTransacional = fotoTransacional;
        this.fotoService = fotoService;
        this.config = config;
        this.clock = clock;
        this.json = json;
        this.validator = validator;
    }
    @Transactional
    public MealResponse publicar(UUID autorId, String chave, MealRequest entrada) {
        if (chave == null || !chave.matches("[a-zA-Z0-9._:-]{1,128}"))
            throw RegraNegocioException.invalido("Informe Idempotency-Key com 1 a 128 caracteres alfanuméricos, ponto, _, : ou -.");
        var request = normalizar(entrada);
        if (request.versao() != null || request.dishes().stream().anyMatch(d -> d.id() != null))
            throw RegraNegocioException.invalido("Criação não aceita versão ou IDs de Dishes.");
        String hash = Hash.sha256(json.writeValueAsString(request));
        var autor = usuarios.buscarParaAtualizacao(autorId).orElseThrow(RegraNegocioException::inexistente);
        var anterior = idempotencias.findByAutorIdAndChave(autorId, chave);
        if (anterior.isPresent()) {
            if (!anterior.get().correspondeAo(hash)) throw RegraNegocioException.conflito("Chave de idempotência já usada com outro conteúdo.");
            // Remonta pelo resultado (estado atual, formato atual), como o GET /meals/{id}.
            var resultado = anterior.get().getResultado();
            if (resultado.getExcluidaEm() != null)
                throw new RegraNegocioException(org.springframework.http.HttpStatus.CONFLICT, "meal_excluida",
                        "Esta publicação já foi excluída.");
            return consultas.consultar(autorId, resultado.getId());
        }
        var restaurante = restaurantes.buscarParaSelecao(request.restauranteId()).orElseThrow(RegraNegocioException::inexistente);
        restaurante.exigirSelecionavel();
        // PostgreSQL armazena microssegundos. A resposta e o cursor usam a mesma precisão.
        var agora = clock.instant().truncatedTo(ChronoUnit.MICROS);
        var data = request.dataRefeicao() == null ? agora.atZone(FUSO).toLocalDate() : request.dataRefeicao();
        fotoTransacional.validarFotosDaMeal(autorId, null, fotosDosPratos(request));
        var meal = meals.saveAndFlush(new Meal(autor, restaurante, request, marcas(request), agora, data));
        fotoTransacional.definirFotosDaMeal(autorId, meal, fotosDosPratos(request));
        var resposta = cards.montar(autorId, List.of(meal)).getFirst();
        idempotencias.save(new PublicacaoIdempotente(autor, meal, chave, hash, agora));
        return resposta;
    }
    @Transactional
    public MealResponse editar(UUID autorId, UUID id, MealRequest entrada) {
        var meal = propria(autorId, id);
        var request = normalizar(entrada);
        var restaurante = restaurantes.buscarParaSelecao(request.restauranteId()).orElseThrow(RegraNegocioException::inexistente);
        // Edição histórica preservada; trocar de restaurante exige um local selecionável.
        if (!meal.getRestaurante().getId().equals(restaurante.getId())) restaurante.exigirSelecionavel();
        var data = request.dataRefeicao() == null ? meal.getDataRefeicao() : request.dataRefeicao();
        fotoTransacional.validarFotosDaMeal(autorId, meal.getId(), fotosDosPratos(request));
        meal.editar(restaurante, request, marcas(request), clock.instant().truncatedTo(ChronoUnit.MICROS), data);
        var removidas = fotoTransacional.definirFotosDaMeal(autorId, meal, fotosDosPratos(request));
        meals.flush();
        agendarLimpezaPosCommit(removidas);
        return cards.montar(autorId, List.of(meal)).getFirst();
    }
    @Transactional
    public void excluir(UUID autorId, UUID id) {
        var meal = propria(autorId, id);
        var fotosParaLimpar = fotoTransacional.encerrarFotosDaMealExcluida(meal);
        meal.excluir(clock.instant());
        meals.flush();
        agendarLimpezaPosCommit(fotosParaLimpar);
    }
    @Transactional(readOnly = true)
    public URI gerarLink(UUID usuarioId, UUID id) {
        var meal = meals.findByIdAndExcluidaEmIsNull(id).orElseThrow(RegraNegocioException::inexistente);
        if (!meal.getAutor().getId().equals(usuarioId)
                && !seguimentos.existsBySeguidorIdAndSeguidoId(usuarioId, meal.getAutor().getId()))
            throw RegraNegocioException.proibido();
        String base = config.urlCompartilhamento().toString();
        return URI.create(base + (base.endsWith("/") ? "" : "/") + id);
    }
    private void agendarLimpezaPosCommit(List<FotoTransacionalService.FotoSubstituida> fotosParaLimpar) {
        if (fotosParaLimpar == null || fotosParaLimpar.isEmpty()) return;
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    fotoService.limparSubstituidas(fotosParaLimpar);
                }
            });
        } else {
            fotoService.limparSubstituidas(fotosParaLimpar);
        }
    }
    private Meal propria(UUID autorId, UUID id) {
        var meal = meals.findByIdAndExcluidaEmIsNull(id).orElseThrow(RegraNegocioException::inexistente);
        if (!meal.getAutor().getId().equals(autorId)) throw RegraNegocioException.proibido();
        return meal;
    }
    /** As fotos do post são as dos pratos, na ordem dos pratos (a 1ª é a capa). */
    private static List<UUID> fotosDosPratos(MealRequest request) {
        return request.dishes().stream().map(DishRequest::fotoId).toList();
    }
    private MealRequest normalizar(MealRequest request) {
        if (request == null || !validator.validate(request).isEmpty())
            throw RegraNegocioException.invalido("Dados da Meal inválidos.");
        if (request.dishes().size() > config.limiteDishes()) throw RegraNegocioException.invalido("Quantidade de Dishes excede o limite.");
        var fotos = fotosDosPratos(request);
        if (new HashSet<>(fotos).size() != fotos.size())
            throw RegraNegocioException.invalido("Use uma foto diferente em cada prato.");
        if (request.review() != null && request.review().length() > config.limiteReview())
            throw RegraNegocioException.invalido("Review excede o limite de caracteres.");
        request.dishes().forEach(d -> Dish.validarNota(d.nota()));
        if (request.dataRefeicao() != null && request.dataRefeicao().isAfter(clock.instant().atZone(FUSO).toLocalDate()))
            throw RegraNegocioException.invalido("A data da refeição não pode estar no futuro.");
        Integer escolhido = request.choiceDishIndex();
        if (escolhido != null && (escolhido < 0 || escolhido >= request.dishes().size()))
            throw RegraNegocioException.invalido("Escolha um dos pratos da publicação para o selo.");
        var pedidas = request.reviewMarks() == null ? List.<MarcaReviewRequest>of() : request.reviewMarks();
        String review;
        if (pedidas.isEmpty()) {
            review = request.review() == null || request.review().isBlank() ? null : request.review().strip();
        } else {
            // Com marcas, aparar a crítica deslocaria os offsets: a API recusa em vez de aparar (o app manda aparado).
            review = request.review();
            if (review == null || review.isBlank()) throw RegraNegocioException.invalido("Marca fora do texto da crítica.");
            if (!review.equals(review.strip()))
                throw RegraNegocioException.invalido("Remova os espaços do começo e do fim da crítica.");
        }
        var normalizado = new MealRequest(request.restauranteId(), request.dishes().stream()
                .map(d -> new DishRequest(d.id(), d.nome().strip(), d.nota().setScale(1),
                        d.preco() == null ? null : d.preco().setScale(2, java.math.RoundingMode.HALF_UP), d.fotoId())).toList(),
                review, List.copyOf(pedidas), escolhido, request.modalidade(), request.dataRefeicao(), request.versao());
        marcas(normalizado);
        return normalizado;
    }
    /** Marcas validadas contra a crítica e os pratos do pedido (já normalizado); lança 400 com o motivo. */
    private static List<MarcaReview.Gravada> marcas(MealRequest request) {
        return request.reviewMarks().stream()
                .map(m -> MarcaReview.validar(m, request.review(), request.dishes().size())).toList();
    }
}
