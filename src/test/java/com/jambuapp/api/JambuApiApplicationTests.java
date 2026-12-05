package com.jambuapp.api;

import static org.assertj.core.api.Assertions.*;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import javax.imageio.ImageIO;
import com.jambuapp.api.autenticacao.*;
import com.jambuapp.api.comum.*;
import com.jambuapp.api.foto.*;
import com.jambuapp.api.meal.*;
import com.jambuapp.api.restaurante.*;
import com.jambuapp.api.restaurante.places.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import com.jambuapp.api.seguimento.*;
import com.jambuapp.api.usuario.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class JambuApiApplicationTests {
    private static final String SENHA = "Senha-ficticia-123!";
    private static final String NOME_TESTE = "Pessoa de teste";
    private static final Instant AGORA = Instant.parse("2026-10-19T15:00:00Z");
    private static final byte[] JPEG_TESTE = gerarJpegTeste(600, 800, Color.GRAY);
    private static final UUID MODERADOR = UUID.fromString("31000000-0000-0000-0000-000000000001");
    @Autowired AutenticacaoService auth;
    @Autowired UsuarioService usuarios;
    @Autowired MealService meals;
    @Autowired ConsultaMealService consultas;
    @Autowired SeguimentoService seguimentos;
    @Autowired RestauranteRepository restaurantes;
    @Autowired RestauranteService restauranteService;
    @Autowired CadastroRestauranteService cadastros;
    @Autowired FotoService fotoService;
    @Autowired ModeracaoService moderacaoService;
    @Autowired ModeracaoTransacionalService moderacaoTransacional;
    @Autowired ProcessadorModeracao processadorModeracao;
    @Autowired ArmazenamentoFotos armazenamentoFotos;
    @Autowired ModeracaoSimulada moderacaoSimulada;
    @Autowired JdbcTemplate jdbc;
    @Autowired jakarta.persistence.EntityManagerFactory entityManagerFactory;
    @Autowired JsonMapper json;
    @Autowired RelogioTeste clock;
    @Autowired PlacesSimulado places;
    @LocalServerPort int porta;
    UUID restaurante;
    @BeforeEach
    void preparar() {
        clock.agora = AGORA;
        places.falhar = false;
        places.chamadas.set(0);
        moderacaoSimulada.falhar = false;
        moderacaoSimulada.sinais = Map.of();
        moderacaoSimulada.chamadas.set(0);
        restaurante = selecionar("teste_" + UUID.randomUUID()).id();
    }
    @AfterEach
    void restaurarRelogio() { clock.agora = AGORA; }

    @Test
    void cadastroNormalizaDadosProtegeHashERejeitaDuplicidades() {
        String nome = "Teste_" + UUID.randomUUID().toString().substring(0, 8);
        var conta = auth.cadastrar(new CadastroRequest(nome, nome + "@example.test", NOME_TESTE, SENHA));
        assertThat(conta.username()).isEqualTo(nome.toLowerCase(Locale.ROOT));
        assertThat(conta.email()).isEqualTo((nome + "@example.test").toLowerCase(Locale.ROOT));
        String hash = jdbc.queryForObject("select senha_hash from usuarios where id = ?", String.class, conta.id());
        assertThat(hash).startsWith("{pbkdf2}").doesNotContain(SENHA);
        assertThatThrownBy(() -> auth.cadastrar(new CadastroRequest(nome.toUpperCase(Locale.ROOT), "outro@example.test", NOME_TESTE, SENHA)))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> auth.cadastrar(new CadastroRequest("outro_" + UUID.randomUUID().toString().substring(0, 8), conta.email(), NOME_TESTE, SENHA)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void cadastroPedeNomeENaoPedeCelular() throws Exception {
        // Decisão 4 (01/12): o cadastro pede nome (como a tela do app) e não pede mais celular.
        String username = "nome_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        var resposta = http("POST", "/api/auth/cadastro", null, json.writeValueAsString(Map.of("username", username,
                "email", username + "@example.test", "nome", "  Lúcas 🍤  ", "senha", SENHA)), null);
        assertThat(resposta.statusCode()).isEqualTo(201);
        var conta = json.readTree(resposta.body());
        assertThat(conta.path("nome").asString()).isEqualTo("Lúcas 🍤");
        assertThat(conta.path("bio").isString()).isTrue();
        assertThat(conta.path("bio").asString()).isEmpty();
        assertThat(conta.has("celular")).isFalse();
        for (String invalido : List.of("   ", "x".repeat(61))) {
            String outro = "nome_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
            assertThat(http("POST", "/api/auth/cadastro", null, json.writeValueAsString(Map.of("username", outro,
                    "email", outro + "@example.test", "nome", invalido, "senha", SENHA)), null).statusCode()).isEqualTo(400);
        }
    }

    @Test
    void contaAtualizaNomeEBioEPerfilCardComentarioESeguidoresMostram() throws Exception {
        var autor = conta();
        var leitor = conta();
        String token = auth.login(new LoginRequest(autor.username(), SENHA)).token();
        String tokenLeitor = auth.login(new LoginRequest(leitor.username(), SENHA)).token();
        var alteracao = new HashMap<String, Object>(Map.of("username", autor.username(), "email", autor.email(),
                "nome", "Ana Jambu", "bio", "Come de tudo em São Luís."));
        var atualizada = http("PUT", "/api/usuarios/me", token, json.writeValueAsString(alteracao), null);
        assertThat(atualizada.statusCode()).isEqualTo(200);
        assertThat(json.readTree(atualizada.body()).path("bio").asString()).isEqualTo("Come de tudo em São Luís.");

        var perfil = json.readTree(http("GET", "/api/usuarios/" + autor.id(), tokenLeitor, null, null).body());
        assertThat(perfil.path("nome").asString()).isEqualTo("Ana Jambu");
        assertThat(perfil.path("bio").asString()).isEqualTo("Come de tudo em São Luís.");

        var post = publicar(autor.id(), "4");
        assertThat(card(tokenLeitor, post.id()).path("autor").path("nome").asString()).isEqualTo("Ana Jambu");
        http("POST", "/api/meals/" + post.id() + "/comentarios", token, "{\"texto\":\"Voltei\"}", "nome-1");
        var comentarios = json.readTree(http("GET", "/api/meals/" + post.id() + "/comentarios", tokenLeitor, null, null).body());
        assertThat(comentarios.path("itens").get(0).path("autor").path("nome").asString()).isEqualTo("Ana Jambu");
        seguimentos.seguir(leitor.id(), autor.id());
        var seguidores = json.readTree(http("GET", "/api/usuarios/" + autor.id() + "/seguidores", tokenLeitor, null, null).body());
        assertThat(seguidores.path("itens").get(0).path("nome").asString()).isEqualTo(NOME_TESTE);

        alteracao.put("bio", "b".repeat(161));
        assertThat(http("PUT", "/api/usuarios/me", token, json.writeValueAsString(alteracao), null).statusCode()).isEqualTo(400);
        alteracao.remove("bio");
        var semBio = http("PUT", "/api/usuarios/me", token, json.writeValueAsString(alteracao), null);
        assertThat(semBio.statusCode()).isEqualTo(200);
        assertThat(json.readTree(semBio.body()).path("bio").asString()).isEmpty();
    }

    @Test
    void sessaoExpiraRevogaEGuardaSomenteHashDoToken() {
        var conta = conta();
        var sessao = auth.login(new LoginRequest(conta.email(), SENHA));
        var principal = auth.autenticar(sessao.token()).orElseThrow();
        String hash = jdbc.queryForObject("select token_hash from tokens_acesso where sessao_id = ?", String.class, principal.sessaoId());
        assertThat(hash).isEqualTo(Hash.sha256(sessao.token())).isNotEqualTo(sessao.token());
        clock.agora = sessao.expiraEm();
        assertThat(auth.autenticar(sessao.token())).isEmpty();
        clock.agora = AGORA;
        auth.revogar(principal.sessaoId());
        assertThat(auth.autenticar(sessao.token())).isEmpty();
        assertThatThrownBy(() -> auth.login(new LoginRequest(conta.username(), "incorreta")))
                .isInstanceOf(RegraNegocioException.class);
    }

    @Test
    void publicaPersisteIdempotenciaAposEdicaoEExclusao() {
        var autor = conta();
        var pedido = pedido(autor.id(), "5", "4", "1");
        var original = meals.publicar(autor.id(), "rede-instavel", pedido);
        assertThat(consultas.consultar(autor.id(), original.id())).isEqualTo(original);
        assertThat(original.notaOverall()).isEqualByComparingTo("3.33");
        assertThat(original.dataRefeicao()).isEqualTo(LocalDate.of(2026, 10, 19));
        var editado = editar(original, restaurante, "0.5");
        meals.editar(autor.id(), original.id(), editado);
        // P1-5: a repetição remonta a Meal pelo resultado_id, então devolve o estado atual (sem snapshot).
        var repetida = meals.publicar(autor.id(), "rede-instavel", pedido);
        assertThat(repetida.id()).isEqualTo(original.id());
        assertThat(repetida.notaOverall()).isEqualByComparingTo("0.5");
        assertThat(repetida).isEqualTo(consultas.consultar(autor.id(), original.id()));
        assertThatThrownBy(() -> meals.publicar(autor.id(), "rede-instavel", pedido(autor.id(), "1")))
                .isInstanceOf(RegraNegocioException.class).hasMessageContaining("idempotência");
        meals.excluir(autor.id(), original.id());
        assertThatThrownBy(() -> meals.publicar(autor.id(), "rede-instavel", pedido))
                .isInstanceOfSatisfying(RegraNegocioException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(org.springframework.http.HttpStatus.CONFLICT);
                    assertThat(e.getCodigo()).isEqualTo("meal_excluida");
                });
        assertThatThrownBy(() -> consultas.consultar(autor.id(), original.id())).isInstanceOf(RegraNegocioException.class);
        assertThat(totalMeals(autor.id())).isEqualTo(1);
    }

    @Test
    void dishGuardaPrecoOpcionalEAColunaAntigaDeComeriaNovamenteContinuaFalse() {
        // Decisão 2 (01/12): comeriaNovamente saiu do contrato; as colunas ficam no banco (NOT NULL DEFAULT false).
        // Preço continua opcional: ausente fica null, nunca 0.
        UUID autor = conta().id();
        var pedido = new MealRequest(restaurante, List.of(
                new DishRequest(null, "Tacacá", new BigDecimal("4.5"), new BigDecimal("32.5"), foto(autor)),
                new DishRequest(null, "Pato no tucupi", new BigDecimal("4"), null, foto(autor))),
                null, null, null, null);
        var meal = meals.publicar(autor, "dish-completo", pedido);
        assertThat(meal.dishes()).extracting(DishResponse::preco).containsExactly(new BigDecimal("32.50"), null);
        assertThat(consultas.consultar(autor, meal.id())).isEqualTo(meal);
        assertThat(jdbc.queryForList("select comeria_novamente from dishes where meal_id = ?", Boolean.class, meal.id()))
                .containsOnly(false);
        assertThat(jdbc.queryForObject("select comeria_novamente from meals where id = ?", Boolean.class, meal.id())).isFalse();
        assertThat(jdbc.queryForList("""
                select table_name from information_schema.columns
                where column_name = 'comeria_novamente' and is_nullable = 'NO' and column_default = 'false'
                order by table_name""", String.class)).containsExactly("dishes", "meals");
        // Campos opcionais ausentes ficam fora do JSON do pedido (hash de idempotência estável).
        assertThat(json.writeValueAsString(new DishRequest(null, "Prato", new BigDecimal("4.5"), UUID.randomUUID())))
                .doesNotContain("comeriaNovamente", "preco");
        assertThatThrownBy(() -> meals.publicar(autor, "preco-negativo", new MealRequest(restaurante,
                List.of(new DishRequest(null, "Prato", new BigDecimal("4"), new BigDecimal("-1"), foto(autor))),
                null, null, null, null)))
                .isInstanceOf(RegraNegocioException.class);
    }

    @Test
    void curtirEhUmaVezPorPessoaEDescurtirRemove() throws Exception {
        // T20: PUT e DELETE idempotentes; só contas autenticadas; Meal excluída não recebe curtida.
        var autor = conta();
        var leitor = conta();
        var meal = publicar(autor.id(), "4");
        String tokenAutor = auth.login(new LoginRequest(autor.username(), SENHA)).token();
        String tokenLeitor = auth.login(new LoginRequest(leitor.username(), SENHA)).token();
        String caminho = "/api/meals/" + meal.id() + "/curtida";
        assertThat(http("PUT", caminho, null, null, null).statusCode()).isEqualTo(401);
        assertThat(http("PUT", caminho, tokenLeitor, null, null).statusCode()).isEqualTo(204);
        assertThat(http("PUT", caminho, tokenLeitor, null, null).statusCode()).isEqualTo(204);
        assertThat(json.readTree(http("GET", "/api/meals/" + meal.id() + "/curtidas", tokenLeitor, null, null).body()).path("quantidade").asInt())
                .isEqualTo(1);
        assertThat(http("PUT", caminho, tokenAutor, null, null).statusCode()).isEqualTo(204);
        var resumoAutor = json.readTree(http("GET", "/api/meals/" + meal.id() + "/curtidas", tokenAutor, null, null).body());
        assertThat(resumoAutor.path("quantidade").asInt()).isEqualTo(2);
        assertThat(resumoAutor.path("curtidaPorMim").asBoolean()).isTrue();
        assertThat(http("DELETE", caminho, tokenLeitor, null, null).statusCode()).isEqualTo(204);
        assertThat(http("DELETE", caminho, tokenLeitor, null, null).statusCode()).isEqualTo(204);
        var resumoLeitor = json.readTree(http("GET", "/api/meals/" + meal.id() + "/curtidas", tokenLeitor, null, null).body());
        assertThat(resumoLeitor.path("quantidade").asInt()).isEqualTo(1);
        assertThat(resumoLeitor.path("curtidaPorMim").asBoolean()).isFalse();
        assertThat(jdbc.queryForObject("select count(*) from curtidas where meal_id = ?", Integer.class, meal.id())).isEqualTo(1);
        meals.excluir(autor.id(), meal.id());
        assertThat(http("PUT", caminho, tokenLeitor, null, null).statusCode()).isEqualTo(404);
        assertThat(http("PUT", "/api/meals/" + UUID.randomUUID() + "/curtida", tokenLeitor, null, null).statusCode()).isEqualTo(404);
    }

    @Test
    void feedTemAbasParaVoceComOsPropriosPostsESeguindoSoDeQuemEuSigo() throws Exception {
        // T19 (RN-30, RN-31, AC10, F1, F2): "Seguindo" mostra só quem eu sigo. Decisão 3 (01/12, revê a RN-32):
        // "Para você" mostra todos, inclusive os meus posts.
        var eu = conta();
        var seguido = conta();
        var outro = conta();
        var semSeguir = conta();
        seguimentos.seguir(eu.id(), seguido.id());
        var meu = publicar(eu.id(), "4");
        String nomeLugar = "Lugar do feed " + UUID.randomUUID();
        UUID lugar = cadastros.cadastrar(seguido.id(), UUID.randomUUID().toString(), new CadastroRestauranteRequest(nomeLugar,
                -2.53, -44.30, CategoriaRestaurante.RESTAURANTE, null, null, Set.of())).restaurante().id();
        var doSeguido = meals.publicar(seguido.id(), UUID.randomUUID().toString(), new MealRequest(lugar,
                List.of(new DishRequest(null, "Prato do feed", new BigDecimal("4.5"), foto(seguido.id()))),
                null, null, null, null));
        var doOutro = publicar(outro.id(), "3");
        String token = auth.login(new LoginRequest(eu.username(), SENHA)).token();
        assertThat(http("GET", "/api/feed?aba=PARA_VOCE", null, null, null).statusCode()).isEqualTo(401);
        assertThat(http("GET", "/api/feed", token, null, null).statusCode()).isEqualTo(400);
        assertThat(http("GET", "/api/feed?aba=TODOS", token, null, null).statusCode()).isEqualTo(400);
        assertThat(http("GET", "/api/feed?aba=PARA_VOCE&limite=999", token, null, null).statusCode()).isEqualTo(400);
        var paraVoce = feedCompleto(token, "PARA_VOCE");
        assertThat(paraVoce).contains(doSeguido.id(), doOutro.id(), meu.id());
        assertThat(paraVoce).doesNotHaveDuplicates();
        assertThat(feedCompleto(token, "SEGUINDO")).containsExactly(doSeguido.id());
        // Quem não segue ninguém recebe a aba vazia; o app mostra "Siga pessoas para ver os posts delas aqui".
        String tokenSemSeguir = auth.login(new LoginRequest(semSeguir.username(), SENHA)).token();
        assertThat(feedCompleto(tokenSemSeguir, "SEGUINDO")).isEmpty();
        // O card traz a Meal e o nome do restaurante, que vem do catálogo do Jambu.
        var item = json.readTree(http("GET", "/api/feed?aba=SEGUINDO", token, null, null).body()).path("itens").get(0);
        assertThat(item.path("id").asString()).isEqualTo(doSeguido.id().toString());
        assertThat(item.path("restaurante").path("nome").asString()).isEqualTo(nomeLugar);
        // Post excluído sai do feed.
        meals.excluir(seguido.id(), doSeguido.id());
        assertThat(feedCompleto(token, "SEGUINDO")).isEmpty();
        assertThat(feedCompleto(token, "PARA_VOCE")).doesNotContain(doSeguido.id());
    }

    @Test
    void feedMostraTotalDeCurtidasECurtidaPorMim() throws Exception {
        // T19: o card do feed traz o total de curtidas e se a pessoa que vê já curtiu (RN-33: tocar de novo descurte).
        var leitor = conta();
        var autor = conta();
        var fa = conta();
        var post = publicar(autor.id(), "4");
        var semCurtidas = publicar(autor.id(), "3");
        String tokenLeitor = auth.login(new LoginRequest(leitor.username(), SENHA)).token();
        String tokenFa = auth.login(new LoginRequest(fa.username(), SENHA)).token();
        http("PUT", "/api/meals/" + post.id() + "/curtida", tokenLeitor, null, null);
        http("PUT", "/api/meals/" + post.id() + "/curtida", tokenFa, null, null);
        var item = itemDoFeed(tokenLeitor, post.id());
        assertThat(item.path("curtidas").asLong()).isEqualTo(2);
        assertThat(item.path("curtidaPorMim").asBoolean()).isTrue();
        var vazio = itemDoFeed(tokenLeitor, semCurtidas.id());
        assertThat(vazio.path("curtidas").asLong()).isZero();
        assertThat(vazio.path("curtidaPorMim").isBoolean()).isTrue();
        assertThat(vazio.path("curtidaPorMim").asBoolean()).isFalse();
        http("DELETE", "/api/meals/" + post.id() + "/curtida", tokenLeitor, null, null);
        var depois = itemDoFeed(tokenLeitor, post.id());
        assertThat(depois.path("curtidas").asLong()).isEqualTo(1);
        assertThat(depois.path("curtidaPorMim").asBoolean()).isFalse();
    }

    @Test
    void comentarEListarComentariosDeUmPost() throws Exception {
        // T21 (RN-34): qualquer conta comenta post ativo; a lista vai do mais antigo ao mais novo.
        var autor = conta();
        var leitor = conta();
        var post = publicar(autor.id(), "4");
        String tokenAutor = auth.login(new LoginRequest(autor.username(), SENHA)).token();
        String tokenLeitor = auth.login(new LoginRequest(leitor.username(), SENHA)).token();
        String caminho = "/api/meals/" + post.id() + "/comentarios";
        assertThat(http("POST", caminho, null, "{\"texto\":\"Oi\"}", "c1").statusCode()).isEqualTo(401);
        assertThat(http("POST", caminho, tokenLeitor, "{\"texto\":\"Oi\"}", null).statusCode()).isEqualTo(400);
        assertThat(http("POST", caminho, tokenLeitor, "{\"texto\":\"   \"}", "c-vazio").statusCode()).isEqualTo(400);
        assertThat(http("POST", caminho, tokenLeitor, "{\"texto\":\"" + "a".repeat(1001) + "\"}", "c-longo").statusCode()).isEqualTo(400);
        assertThat(http("POST", "/api/meals/" + UUID.randomUUID() + "/comentarios", tokenLeitor, "{\"texto\":\"Oi\"}", "c-404").statusCode())
                .isEqualTo(404);
        var primeiro = http("POST", caminho, tokenLeitor, "{\"texto\":\"  Que tacacá bonito!  \"}", "c1");
        assertThat(primeiro.statusCode()).isEqualTo(201);
        var corpo = json.readTree(primeiro.body());
        assertThat(corpo.path("texto").asString()).isEqualTo("Que tacacá bonito!");
        assertThat(corpo.path("autor").path("id").asString()).isEqualTo(leitor.id().toString());
        // Reenviar com a mesma chave devolve o mesmo comentário; outra mensagem com a mesma chave é conflito.
        var repetido = http("POST", caminho, tokenLeitor, "{\"texto\":\"Que tacacá bonito!\"}", "c1");
        assertThat(repetido.statusCode()).isEqualTo(201);
        assertThat(json.readTree(repetido.body()).path("id").asString()).isEqualTo(corpo.path("id").asString());
        assertThat(http("POST", caminho, tokenLeitor, "{\"texto\":\"Outro texto\"}", "c1").statusCode()).isEqualTo(409);
        clock.agora = clock.agora.plusSeconds(1);
        assertThat(http("POST", caminho, tokenAutor, "{\"texto\":\"Obrigado!\"}", "c2").statusCode()).isEqualTo(201);
        clock.agora = clock.agora.plusSeconds(1);
        assertThat(http("POST", caminho, tokenLeitor, "{\"texto\":\"Volto lá\"}", "c3").statusCode()).isEqualTo(201);
        var pagina1 = json.readTree(http("GET", caminho + "?limite=2", tokenLeitor, null, null).body());
        assertThat(pagina1.path("itens")).extracting(i -> i.path("texto").asString()).containsExactly("Que tacacá bonito!", "Obrigado!");
        var pagina2 = json.readTree(http("GET", caminho + "?limite=2&cursor=" + pagina1.path("proximoCursor").asString(), tokenLeitor, null, null).body());
        assertThat(pagina2.path("itens")).extracting(i -> i.path("texto").asString()).containsExactly("Volto lá");
        assertThat(pagina2.path("proximoCursor").isNull()).isTrue();
        assertThat(jdbc.queryForObject("select count(*) from comentarios where meal_id = ?", Integer.class, post.id())).isEqualTo(3);
        // Post excluído: sem comentários novos nem lista.
        meals.excluir(autor.id(), post.id());
        assertThat(http("GET", caminho, tokenLeitor, null, null).statusCode()).isEqualTo(404);
        assertThat(http("POST", caminho, tokenLeitor, "{\"texto\":\"Oi\"}", "c4").statusCode()).isEqualTo(404);
    }

    @Test
    void comentarioSoEhExcluidoPeloAutorDeleOuPeloDonoDoPost() throws Exception {
        // T21 (RN-34, AC13, F7): autor do comentário e dono do post excluem; uma terceira conta não.
        var dono = conta();
        var comentarista = conta();
        var terceira = conta();
        var post = publicar(dono.id(), "4");
        var outroPost = publicar(dono.id(), "3");
        String tokenDono = auth.login(new LoginRequest(dono.username(), SENHA)).token();
        String tokenComentarista = auth.login(new LoginRequest(comentarista.username(), SENHA)).token();
        String tokenTerceira = auth.login(new LoginRequest(terceira.username(), SENHA)).token();
        String base = "/api/meals/" + post.id() + "/comentarios";
        String c1 = json.readTree(http("POST", base, tokenComentarista, "{\"texto\":\"Primeiro\"}", "x1").body()).path("id").asString();
        String c2 = json.readTree(http("POST", base, tokenComentarista, "{\"texto\":\"Segundo\"}", "x2").body()).path("id").asString();
        String c3 = json.readTree(http("POST", base, tokenTerceira, "{\"texto\":\"Terceiro\"}", "x3").body()).path("id").asString();
        assertThat(http("DELETE", base + "/" + c1, null, null, null).statusCode()).isEqualTo(401);
        assertThat(http("DELETE", base + "/" + c1, tokenTerceira, null, null).statusCode()).isEqualTo(403);
        assertThat(http("DELETE", base + "/" + UUID.randomUUID(), tokenDono, null, null).statusCode()).isEqualTo(404);
        // O comentário precisa ser daquele post.
        assertThat(http("DELETE", "/api/meals/" + outroPost.id() + "/comentarios/" + c1, tokenDono, null, null).statusCode()).isEqualTo(404);
        assertThat(http("DELETE", base + "/" + c1, tokenComentarista, null, null).statusCode()).isEqualTo(204);
        assertThat(http("DELETE", base + "/" + c1, tokenComentarista, null, null).statusCode()).isEqualTo(204);
        assertThat(http("DELETE", base + "/" + c2, tokenDono, null, null).statusCode()).isEqualTo(204);
        assertThat(http("DELETE", base + "/" + c1, tokenTerceira, null, null).statusCode()).isEqualTo(403);
        var lista = json.readTree(http("GET", base, tokenTerceira, null, null).body());
        assertThat(lista.path("itens")).extracting(i -> i.path("id").asString()).containsExactly(c3);
        assertThat(jdbc.queryForObject("select count(*) from comentarios where meal_id = ? and excluido_em is not null",
                Integer.class, post.id())).isEqualTo(2);
    }

    @Test
    void feedMostraTotalDeComentariosAtivos() throws Exception {
        // T21: o card do feed traz quantos comentários o post tem; excluído não conta.
        var leitor = conta();
        var autor = conta();
        var post = publicar(autor.id(), "4");
        var semComentario = publicar(autor.id(), "3");
        String tokenLeitor = auth.login(new LoginRequest(leitor.username(), SENHA)).token();
        String base = "/api/meals/" + post.id() + "/comentarios";
        http("POST", base, tokenLeitor, "{\"texto\":\"Um\"}", "f1");
        String dois = json.readTree(http("POST", base, tokenLeitor, "{\"texto\":\"Dois\"}", "f2").body()).path("id").asString();
        assertThat(itemDoFeed(tokenLeitor, post.id()).path("comentarios").asLong()).isEqualTo(2);
        assertThat(itemDoFeed(tokenLeitor, semComentario.id()).path("comentarios").asLong()).isZero();
        http("DELETE", base + "/" + dois, tokenLeitor, null, null);
        assertThat(itemDoFeed(tokenLeitor, post.id()).path("comentarios").asLong()).isEqualTo(1);
    }

    @Test
    void cardDeMealIgualNoFeedConsultaPerfilERestaurante() throws Exception {
        // Card único: o mesmo post, visto pela mesma pessoa, sai igual no feed, na consulta, no perfil e no restaurante,
        // com o restaurante do catálogo (nome, bairro, categoria) e os contadores no próprio card.
        var leitor = conta();
        var autor = conta();
        String nomeLugar = "Lugar do card " + UUID.randomUUID();
        UUID lugar = cadastros.cadastrar(autor.id(), UUID.randomUUID().toString(), new CadastroRestauranteRequest(nomeLugar,
                -2.53, -44.30, CategoriaRestaurante.LANCHONETE, null, null, Set.of())).restaurante().id();
        var post = meals.publicar(autor.id(), UUID.randomUUID().toString(), new MealRequest(lugar,
                List.of(new DishRequest(null, "Prato do card", new BigDecimal("4"), foto(autor.id()))),
                null, null, null, null));
        String token = auth.login(new LoginRequest(leitor.username(), SENHA)).token();
        http("PUT", "/api/meals/" + post.id() + "/curtida", token, null, null);
        http("POST", "/api/meals/" + post.id() + "/comentarios", token, "{\"texto\":\"Bom\"}", "card-1");

        var noFeed = itemDoFeed(token, post.id());
        var consultado = json.readTree(http("GET", "/api/meals/" + post.id(), token, null, null).body());
        var noPerfil = itemDaLista("/api/usuarios/" + autor.id() + "/meals", token, post.id());
        var noRestaurante = itemDaLista("/api/restaurantes/" + lugar + "/meals", token, post.id());
        assertThat(consultado).isEqualTo(noFeed).isEqualTo(noPerfil).isEqualTo(noRestaurante);

        assertThat(noFeed.has("meal")).isFalse();
        assertThat(noFeed.path("restaurante").path("nome").asString()).isEqualTo(nomeLugar);
        assertThat(noFeed.path("restaurante").path("categoria").asString()).isEqualTo("LANCHONETE");
        assertThat(noFeed.path("restaurante").path("bairro").asString()).isEqualTo(restauranteService.consultar(lugar).bairro());
        assertThat(noFeed.path("restaurante").has("googlePlaceId")).isFalse();
        assertThat(noFeed.path("curtidas").asLong()).isEqualTo(1);
        assertThat(noFeed.path("comentarios").asLong()).isEqualTo(1);
        assertThat(noFeed.path("curtidaPorMim").asBoolean()).isTrue();
    }

    @Test
    void cardTrazAvatarSoAprovadoSeguindoAutorETamanhoDasFotos() throws Exception {
        // Card único: avatar só depois de aprovado (pendente nunca vaza), seguindoAutor depende de quem lê
        // e cada foto traz largura/altura para o app reservar o espaço sem baixar a imagem.
        var autor = conta();
        var leitor = conta();
        UUID fotoPerfil = fotoService.enviarPerfilBytes(autor.id(), JPEG_TESTE).id();
        UUID fotoPost = fotoService.enviarSoltaBytes(autor.id(), JPEG_TESTE).id();
        var post = meals.publicar(autor.id(), UUID.randomUUID().toString(), new MealRequest(restaurante,
                List.of(new DishRequest(null, "Prato", new BigDecimal("4"), fotoPost)), null, null, null, null));
        String token = auth.login(new LoginRequest(leitor.username(), SENHA)).token();
        String tokenAutor = auth.login(new LoginRequest(autor.username(), SENHA)).token();

        var pendente = card(token, post.id());
        assertThat(pendente.path("autor").path("avatar").isNull()).isTrue();
        assertThat(pendente.path("dishes").get(0).path("foto").isNull()).isTrue();
        assertThat(pendente.path("seguindoAutor").asBoolean()).isFalse();

        processarFilaAte(fotoPerfil, fotoPost);
        seguimentos.seguir(leitor.id(), autor.id());
        var aprovado = card(token, post.id());
        assertThat(aprovado.path("autor").path("avatar").path("id").asString()).isEqualTo(fotoPerfil.toString());
        assertThat(aprovado.path("autor").path("avatar").path("url").asString()).isEqualTo("/api/fotos/" + fotoPerfil + "/conteudo");
        assertThat(aprovado.path("dishes").get(0).path("foto").path("id").asString()).isEqualTo(fotoPost.toString());
        assertThat(aprovado.path("dishes").get(0).path("foto").path("largura").asInt()).isEqualTo(600);
        assertThat(aprovado.path("dishes").get(0).path("foto").path("altura").asInt()).isEqualTo(800);
        assertThat(aprovado.path("seguindoAutor").asBoolean()).isTrue();
        // O próprio post nunca é "seguindo"; deixar de seguir volta a false.
        assertThat(card(tokenAutor, post.id()).path("seguindoAutor").asBoolean()).isFalse();
        seguimentos.deixarDeSeguir(leitor.id(), autor.id());
        assertThat(card(token, post.id()).path("seguindoAutor").asBoolean()).isFalse();
    }

    @Test
    void cardMontaPaginaComConsultasConstantes() throws Exception {
        // Sem N+1: uma página de 20 Meals, de 20 autores diferentes, faz as mesmas consultas que uma página de 1.
        var leitor = conta();
        String token = auth.login(new LoginRequest(leitor.username(), SENHA)).token();
        UUID cheio = restaurante;
        for (int i = 0; i < 20; i++) publicar(conta().id(), "4");
        UUID sozinho = selecionar("teste_" + UUID.randomUUID()).id();
        restaurante = sozinho;
        publicar(conta().id(), "3");
        long umaMeal = consultasPreparadas(() -> assertThat(listaDeMeals("/api/restaurantes/" + sozinho + "/meals?limite=20", token)).hasSize(1));
        long vinteMeals = consultasPreparadas(() -> assertThat(listaDeMeals("/api/restaurantes/" + cheio + "/meals?limite=20", token)).hasSize(20));
        assertThat(vinteMeals).isEqualTo(umaMeal);
    }

    @Test
    void publicaUmaFotoPorPratoNaOrdemDosPratosEACapaEOPrimeiro() throws Exception {
        // Decisão 1 (01/12): cada prato tem a sua foto; a capa do post é a foto do 1º prato. A ordem é a dos pratos.
        var autor = conta();
        String token = auth.login(new LoginRequest(autor.username(), SENHA)).token();
        var fotos = fotosAprovadas(autor.id(), 2);
        var resposta = http("POST", "/api/meals", token, json.writeValueAsString(pedidoPorPrato(null,
                List.of(prato(null, "Primeiro", "4", fotos.get(1)), prato(null, "Segundo", "5", fotos.get(0))))), "prato-foto-1");
        assertThat(resposta.statusCode()).isEqualTo(201);
        var card = json.readTree(resposta.body());
        assertThat(card.has("fotos")).isFalse();
        assertThat(card.path("dishes").get(0).path("foto").path("id").asString()).isEqualTo(fotos.get(1).toString());
        assertThat(card.path("dishes").get(0).path("foto").path("largura").asInt()).isEqualTo(600);
        assertThat(card.path("dishes").get(1).path("foto").path("id").asString()).isEqualTo(fotos.get(0).toString());
    }

    @Test
    void mesmaFotoEmDoisPratosOuPratoSemFotoRecusaSemPublicar() throws Exception {
        var autor = conta();
        String token = auth.login(new LoginRequest(autor.username(), SENHA)).token();
        UUID uma = fotosAprovadas(autor.id(), 1).getFirst();
        var repetida = http("POST", "/api/meals", token, json.writeValueAsString(pedidoPorPrato(null,
                List.of(prato(null, "Um", "4", uma), prato(null, "Dois", "4", uma)))), "repetida");
        assertThat(repetida.statusCode()).isEqualTo(400);
        assertThat(json.readTree(repetida.body()).path("detail").asString()).isEqualTo("Use uma foto diferente em cada prato.");
        var semFoto = http("POST", "/api/meals", token, json.writeValueAsString(pedidoPorPrato(null,
                List.of(prato(null, "Um", "4", uma), prato(null, "Dois", "4", null)))), "sem-foto");
        assertThat(semFoto.statusCode()).isEqualTo(400);
        assertThat(json.readTree(semFoto.body()).path("campos").findValuesAsString("campo")).contains("dishes[1].fotoId");
        assertThat(totalMeals(autor.id())).isZero();
    }

    @Test
    void edicaoTrocaAFotoDeUmPratoERemoveSoAAntiga() throws Exception {
        var autor = conta();
        var leitor = conta();
        String token = auth.login(new LoginRequest(autor.username(), SENHA)).token();
        String tokenLeitor = auth.login(new LoginRequest(leitor.username(), SENHA)).token();
        var fotos = fotosAprovadas(autor.id(), 3);
        var criado = json.readTree(http("POST", "/api/meals", token, json.writeValueAsString(pedidoPorPrato(null,
                List.of(prato(null, "Um", "4", fotos.get(0)), prato(null, "Dois", "5", fotos.get(1))))), "edicao-foto").body());
        UUID mealId = UUID.fromString(criado.path("id").asString());
        UUID prato1 = UUID.fromString(criado.path("dishes").get(0).path("id").asString());
        UUID prato2 = UUID.fromString(criado.path("dishes").get(1).path("id").asString());
        var edicao = pedidoPorPrato(criado.path("versao").asLong(),
                List.of(prato(prato1, "Um", "4", fotos.get(0)), prato(prato2, "Dois", "5", fotos.get(2))));
        var editado = http("PUT", "/api/meals/" + mealId, token, json.writeValueAsString(edicao), null);
        assertThat(editado.statusCode()).isEqualTo(200);
        var card = card(tokenLeitor, mealId);
        assertThat(card.path("dishes").get(0).path("foto").path("id").asString()).isEqualTo(fotos.get(0).toString());
        assertThat(card.path("dishes").get(1).path("foto").path("id").asString()).isEqualTo(fotos.get(2).toString());
        assertThat(httpBytes("/api/fotos/" + fotos.get(1) + "/conteudo", tokenLeitor).statusCode()).isEqualTo(404);
        assertThat(httpBytes("/api/fotos/" + fotos.get(0) + "/conteudo", tokenLeitor).statusCode()).isEqualTo(200);
    }

    @Test
    void fotoPendenteDoPratoNaoApareceParaQuemLe() throws Exception {
        var autor = conta();
        var leitor = conta();
        String token = auth.login(new LoginRequest(autor.username(), SENHA)).token();
        UUID aprovada = fotosAprovadas(autor.id(), 1).getFirst();
        UUID pendente = foto(autor.id());
        var criado = json.readTree(http("POST", "/api/meals", token, json.writeValueAsString(pedidoPorPrato(null,
                List.of(prato(null, "Um", "4", aprovada), prato(null, "Dois", "5", pendente)))), "pendente").body());
        String tokenLeitor = auth.login(new LoginRequest(leitor.username(), SENHA)).token();
        var card = card(tokenLeitor, UUID.fromString(criado.path("id").asString()));
        assertThat(card.path("dishes").get(0).path("foto").path("id").asString()).isEqualTo(aprovada.toString());
        assertThat(card.path("dishes").get(1).path("foto").isNull()).isTrue();
    }

    @Test
    void publicaChoiceEMarcasDaCriticaEDevolveComIdsDosPratos() throws Exception {
        // Decisões 7 e 8 (01/12): o pedido aponta para o prato pela posição; a resposta devolve o id.
        // Offsets em UTF-16, como o TextInput: o emoji do começo ocupa 2 posições.
        var autor = conta();
        String token = auth.login(new LoginRequest(autor.username(), SENHA)).token();
        var fotos = fotosAprovadas(autor.id(), 2);
        var corpo = pedidoPorPrato(null, List.of(prato(null, "Tacacá", "5", fotos.get(0)), prato(null, "Pato no tucupi", "4", fotos.get(1))));
        corpo.put("review", "🍤 Pato bom, veja o site");
        corpo.put("choiceDishIndex", 1);
        corpo.put("reviewMarks", List.of(
                Map.of("type", "dish", "start", 3, "end", 7, "dishIndex", 1),
                Map.of("type", "bold", "start", 8, "end", 11),
                Map.of("type", "link", "start", 20, "end", 24, "url", "https://jambu.app/sobre")));
        var resposta = http("POST", "/api/meals", token, json.writeValueAsString(corpo), "choice-marcas");
        assertThat(resposta.statusCode()).isEqualTo(201);
        var criado = json.readTree(resposta.body());
        String pato = criado.path("dishes").get(1).path("id").asString();
        assertThat(criado.path("choiceDishId").asString()).isEqualTo(pato);
        var marcas = criado.path("reviewMarks");
        assertThat(marcas.size()).isEqualTo(3);
        assertThat(marcas.get(0).path("dishId").asString()).isEqualTo(pato);
        assertThat(marcas.get(0).has("dishIndex")).isFalse();
        assertThat(marcas.get(1).path("type").asString()).isEqualTo("bold");
        assertThat(marcas.get(2).path("url").asString()).isEqualTo("https://jambu.app/sobre");
        assertThat(card(token, UUID.fromString(criado.path("id").asString()))).isEqualTo(criado);
        // Sem Choice nem marcas: null e lista vazia.
        var simples = json.readTree(http("POST", "/api/meals", token, json.writeValueAsString(pedidoPorPrato(null,
                List.of(prato(null, "Só um", "3", fotosAprovadas(autor.id(), 1).getFirst())))), "sem-choice").body());
        assertThat(simples.path("choiceDishId").isNull()).isTrue();
        assertThat(simples.path("reviewMarks").isArray()).isTrue();
        assertThat(simples.path("reviewMarks").isEmpty()).isTrue();
    }

    @Test
    void choiceEMarcasInvalidasSaoRecusadasComOMotivo() throws Exception {
        var autor = conta();
        String token = auth.login(new LoginRequest(autor.username(), SENHA)).token();
        var fotos = fotosAprovadas(autor.id(), 2);
        java.util.function.BiFunction<Map<String, Object>, String, String> motivo = (extra, review) -> {
            var corpo = pedidoPorPrato(null, List.of(prato(null, "Um", "4", fotos.get(0)), prato(null, "Dois", "4", fotos.get(1))));
            corpo.put("review", review);
            corpo.putAll(extra);
            try {
                var resposta = http("POST", "/api/meals", token, json.writeValueAsString(corpo), UUID.randomUUID().toString());
                assertThat(resposta.statusCode()).isEqualTo(400);
                return json.readTree(resposta.body()).path("detail").asString();
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        };
        String texto = "Muito bom mesmo";
        java.util.function.Function<Map<String, Object>, Map<String, Object>> marca = m -> Map.<String, Object>of("reviewMarks", List.of(m));
        assertThat(motivo.apply(Map.<String, Object>of("choiceDishIndex", 2), texto)).isEqualTo("Escolha um dos pratos da publicação para o selo.");
        for (String url : List.of("http://jambu.app", "javascript:alert(1)", "data:text/html,oi", "https://user:senha@jambu.app", "https://"))
            assertThat(motivo.apply(marca.apply(Map.<String, Object>of("type", "link", "start", 0, "end", 5, "url", url)), texto))
                    .as(url).isEqualTo("Use um link https:// válido.");
        assertThat(motivo.apply(marca.apply(Map.<String, Object>of("type", "link", "start", 0, "end", 5, "url", "https://jambu.app/" + "a".repeat(2040))), texto))
                .isEqualTo("Use um link https:// válido.");
        assertThat(motivo.apply(marca.apply(Map.<String, Object>of("type", "bold", "start", 10, "end", 16)), texto)).isEqualTo("Marca fora do texto da crítica.");
        assertThat(motivo.apply(marca.apply(Map.<String, Object>of("type", "bold", "start", 5, "end", 5)), texto)).isEqualTo("Marca fora do texto da crítica.");
        assertThat(motivo.apply(marca.apply(Map.<String, Object>of("type", "italic", "start", -1, "end", 2)), texto)).isEqualTo("Marca fora do texto da crítica.");
        assertThat(motivo.apply(marca.apply(Map.<String, Object>of("type", "dish", "start", 0, "end", 5, "dishIndex", 2)), texto))
                .isEqualTo("A marca aponta para um prato que não está na publicação.");
        assertThat(motivo.apply(marca.apply(Map.<String, Object>of("type", "bold", "start", 0, "end", 2)), "  Muito bom  "))
                .isEqualTo("Remova os espaços do começo e do fim da crítica.");
        assertThat(totalMeals(autor.id())).isZero();
    }

    @Test
    void edicaoQueApagaOPratoDoChoiceERecusadaETrocarOChoiceVale() throws Exception {
        var autor = conta();
        String token = auth.login(new LoginRequest(autor.username(), SENHA)).token();
        var fotos = fotosAprovadas(autor.id(), 2);
        var corpo = pedidoPorPrato(null, List.of(prato(null, "Um", "4", fotos.get(0)), prato(null, "Dois", "5", fotos.get(1))));
        corpo.put("choiceDishIndex", 1);
        var criado = json.readTree(http("POST", "/api/meals", token, json.writeValueAsString(corpo), "choice-edicao").body());
        UUID mealId = UUID.fromString(criado.path("id").asString());
        UUID um = UUID.fromString(criado.path("dishes").get(0).path("id").asString());
        var soOPrimeiro = pedidoPorPrato(criado.path("versao").asLong(), List.of(prato(um, "Um", "4", fotos.get(0))));
        soOPrimeiro.put("choiceDishIndex", 1);
        assertThat(http("PUT", "/api/meals/" + mealId, token, json.writeValueAsString(soOPrimeiro), null).statusCode()).isEqualTo(400);
        soOPrimeiro.put("choiceDishIndex", 0);
        var editado = http("PUT", "/api/meals/" + mealId, token, json.writeValueAsString(soOPrimeiro), null);
        assertThat(editado.statusCode()).isEqualTo(200);
        assertThat(json.readTree(editado.body()).path("choiceDishId").asString()).isEqualTo(um.toString());
    }

    @Test
    void aceitaAteCinquentaPratosECriticaDeDezMilCaracteres() throws Exception {
        // Decisão 7 (01/12): limites iguais aos da UI (maxDishes = 50, maxReview = 10.000).
        var autor = conta();
        String token = auth.login(new LoginRequest(autor.username(), SENHA)).token();
        List<Map<String, Object>> cinquentaEUm = new ArrayList<>();
        for (int i = 0; i < 51; i++) cinquentaEUm.add(prato(null, "Prato " + i, "4", UUID.randomUUID()));
        assertThat(http("POST", "/api/meals", token, json.writeValueAsString(pedidoPorPrato(null, cinquentaEUm)), "51").statusCode()).isEqualTo(400);
        List<Map<String, Object>> cinquenta = new ArrayList<>();
        for (UUID foto : fotosAprovadas(autor.id(), 50)) cinquenta.add(prato(null, "Prato", "4", foto));
        var corpo = pedidoPorPrato(null, cinquenta);
        corpo.put("review", "a".repeat(10_000));
        var resposta = http("POST", "/api/meals", token, json.writeValueAsString(corpo), "50");
        assertThat(resposta.statusCode()).isEqualTo(201);
        assertThat(json.readTree(resposta.body()).path("dishes").size()).isEqualTo(50);
    }

    @Test
    void comeriaNovamenteSaiuDoContrato() throws Exception {
        // Decisão 2 (01/12): a UI usa só o Choice. Enviar o campo dá 400 (a API recusa campos desconhecidos).
        var autor = conta();
        String token = auth.login(new LoginRequest(autor.username(), SENHA)).token();
        var fotos = fotosAprovadas(autor.id(), 2);
        var comNoPrato = pedidoPorPrato(null, List.<Map<String, Object>>of(new HashMap<String, Object>(Map.of("nome", "Um", "nota", 4, "fotoId", fotos.get(0), "comeriaNovamente", true))));
        assertThat(http("POST", "/api/meals", token, json.writeValueAsString(comNoPrato), "cn-prato").statusCode()).isEqualTo(400);
        var comNaMeal = pedidoPorPrato(null, List.of(prato(null, "Um", "4", fotos.get(0))));
        comNaMeal.put("comeriaNovamente", true);
        assertThat(http("POST", "/api/meals", token, json.writeValueAsString(comNaMeal), "cn-meal").statusCode()).isEqualTo(400);
        var resposta = http("POST", "/api/meals", token, json.writeValueAsString(pedidoPorPrato(null, List.of(prato(null, "Um", "4", fotos.get(1))))), "cn-sem");
        assertThat(resposta.statusCode()).isEqualTo(201);
        assertThat(resposta.body()).doesNotContain("comeriaNovamente");
    }

    @Test
    void fotoAprovadaEPublicaComCacheESemBearer() throws Exception {
        // Decisão 9 (01/12): a foto aprovada é pública pelo id (UUID), com cache de 6 h; o <Image> do app carrega sem token.
        var autor = conta();
        String token = auth.login(new LoginRequest(autor.username(), SENHA)).token();
        UUID fotoPost = fotosAprovadas(autor.id(), 1).getFirst();
        assertThat(http("POST", "/api/meals", token, json.writeValueAsString(pedidoPorPrato(null,
                List.of(prato(null, "Prato", "4", fotoPost)))), "publica").statusCode()).isEqualTo(201);
        UUID fotoPerfil = fotoService.enviarPerfilBytes(autor.id(), JPEG_TESTE).id();
        processarFilaAte(fotoPerfil);
        for (String caminho : List.of("/api/fotos/" + fotoPost + "/conteudo", "/api/fotos/" + fotoPost + "/miniatura",
                "/api/fotos/" + fotoPerfil + "/conteudo")) {
            var resposta = httpBytes(caminho, null);
            assertThat(resposta.statusCode()).as(caminho).isEqualTo(200);
            assertThat(resposta.headers().firstValue("Content-Type")).hasValue("image/jpeg");
            assertThat(resposta.headers().firstValue("X-Content-Type-Options")).hasValue("nosniff");
            assertThat(cacheControl(resposta)).as(caminho).containsExactlyInAnyOrder("public", "max-age=21600");
        }
        // Token vencido ou inválido junto (o app pode mandar sem querer) não atrapalha a imagem pública.
        assertThat(httpBytes("/api/fotos/" + fotoPost + "/conteudo", "token-vencido").statusCode()).isEqualTo(200);
    }

    @Test
    void fotoNaoAprovadaDa404ComOuSemToken() throws Exception {
        // Pendente, solta (aprovada, mas fora de post), removida ou inexistente: o mesmo 404, nunca 401.
        var autor = conta();
        String token = auth.login(new LoginRequest(autor.username(), SENHA)).token();
        var aprovadas = fotosAprovadas(autor.id(), 3);
        UUID pendente = foto(autor.id());
        var criado = json.readTree(http("POST", "/api/meals", token, json.writeValueAsString(pedidoPorPrato(null,
                List.of(prato(null, "Um", "4", aprovadas.get(0)), prato(null, "Dois", "4", pendente)))), "nao-aprovada").body());
        UUID solta = aprovadas.get(2);
        // Trocar a foto do 1º prato remove a antiga.
        var edicao = pedidoPorPrato(criado.path("versao").asLong(), List.of(
                prato(UUID.fromString(criado.path("dishes").get(0).path("id").asString()), "Um", "4", aprovadas.get(1)),
                prato(UUID.fromString(criado.path("dishes").get(1).path("id").asString()), "Dois", "4", pendente)));
        assertThat(http("PUT", "/api/meals/" + criado.path("id").asString(), token, json.writeValueAsString(edicao), null).statusCode())
                .isEqualTo(200);
        UUID removida = aprovadas.get(0);
        for (UUID foto : List.of(pendente, solta, removida, UUID.randomUUID()))
            for (String quem : java.util.Arrays.asList(null, token)) {
                assertThat(httpBytes("/api/fotos/" + foto + "/conteudo", quem).statusCode()).as(foto + " token=" + (quem != null)).isEqualTo(404);
                assertThat(httpBytes("/api/fotos/" + foto + "/miniatura", quem).statusCode()).isEqualTo(404);
            }
        assertThat(httpBytes("/api/fotos/" + aprovadas.get(1) + "/conteudo", null).statusCode()).isEqualTo(200);
    }

    @Test
    void rotasDeFotoQueNaoSaoConteudoContinuamProtegidas() throws Exception {
        var autor = conta();
        UUID foto = fotosAprovadas(autor.id(), 1).getFirst();
        assertThat(http("GET", "/api/fotos/" + foto, null, null, null).statusCode()).isEqualTo(401);
        assertThat(httpBytes("/api/moderacao/fotos/" + foto + "/conteudo", null).statusCode()).isEqualTo(401);
        assertThat(http("DELETE", "/api/fotos/" + foto, null, null, null).statusCode()).isEqualTo(401);
        assertThat(httpMultipart("/api/fotos", null, JPEG_TESTE).statusCode()).isEqualTo(401);
        String token = auth.login(new LoginRequest(autor.username(), SENHA)).token();
        assertThat(http("GET", "/api/fotos/" + foto, token, null, null).headers().firstValue("Cache-Control")).hasValue("no-store");
    }

    @Test
    void rotasDuplicadasSairamEFicaUmaRotaPorRecurso() throws Exception {
        // Fase 3 (contrato): cada recurso tem uma rota. Os aliases antigos deixam de responder como antes.
        var autor = conta();
        String token = auth.login(new LoginRequest(autor.username(), SENHA)).token();
        UUID foto = fotosAprovadas(autor.id(), 1).getFirst();
        assertThat(http("POST", "/api/meals", token, json.writeValueAsString(pedidoPorPrato(null,
                List.of(prato(null, "Prato", "4", foto)))), "rotas").statusCode()).isEqualTo(201);
        assertThat(http("GET", "/api/fotos/" + foto + "/status", token, null, null).statusCode()).isEqualTo(404);
        assertThat(http("GET", "/api/timeline", token, null, null).statusCode()).isEqualTo(404);
        // "sugestoes" agora é só um id inválido de restaurante.
        assertThat(http("GET", "/api/restaurantes/sugestoes?termo=arroz", token, null, null).statusCode()).isEqualTo(400);
        // /api/fotos/perfil cai no padrão /api/fotos/{id}, que não aceita POST.
        assertThat(httpMultipart("/api/fotos/perfil", token, JPEG_TESTE).statusCode()).isEqualTo(405);
        // ?miniatura=true não muda mais nada: a miniatura é só /miniatura.
        var inteira = httpBytes("/api/fotos/" + foto + "/conteudo", null).body();
        assertThat(httpBytes("/api/fotos/" + foto + "/conteudo?miniatura=true", null).body()).isEqualTo(inteira);
        assertThat(httpBytes("/api/fotos/" + foto + "/miniatura", null).body()).isNotEqualTo(inteira);
        // As canônicas seguem de pé.
        assertThat(http("GET", "/api/fotos/" + foto, token, null, null).statusCode()).isEqualTo(200);
        assertThat(httpMultipart("/api/usuarios/me/foto", token, JPEG_TESTE).statusCode()).isEqualTo(201);
        assertThat(http("GET", "/api/feed?aba=SEGUINDO", token, null, null).statusCode()).isEqualTo(200);
    }

    @Test
    void apiDocsDesligadoPorPadrao() throws Exception {
        // O OpenAPI só existe com springdoc.api-docs.enabled=true (teste de contrato); em produção, 404.
        String token = auth.login(new LoginRequest(conta().username(), SENHA)).token();
        assertThat(http("GET", "/v3/api-docs", token, null, null).statusCode()).isEqualTo(404);
    }

    @Test
    void salvarPostEIdempotenteApareceNosSalvosESomeAoTirarOuExcluir() throws Exception {
        // Salvos (01/12): salvar e tirar são idempotentes; o card diz se eu salvei; post excluído some dos salvos.
        var leitor = conta();
        var autor = conta();
        String token = auth.login(new LoginRequest(leitor.username(), SENHA)).token();
        var post = publicar(autor.id(), "4");
        var outro = publicar(autor.id(), "3");
        for (int i = 0; i < 2; i++) {
            assertThat(http("PUT", "/api/meals/" + post.id() + "/salvo", token, null, null).statusCode()).isEqualTo(204);
            assertThat(http("PUT", "/api/meals/" + outro.id() + "/salvo", token, null, null).statusCode()).isEqualTo(204);
        }
        assertThat(card(token, post.id()).path("salvaPorMim").asBoolean()).isTrue();
        assertThat(salvos(token, "meals")).containsExactlyInAnyOrder(post.id().toString(), outro.id().toString());
        // Quem não salvou não vê nada nos próprios salvos, e o card diz false.
        String tokenAutor = auth.login(new LoginRequest(autor.username(), SENHA)).token();
        assertThat(salvos(tokenAutor, "meals")).isEmpty();
        assertThat(card(tokenAutor, post.id()).path("salvaPorMim").isBoolean()).isTrue();
        assertThat(card(tokenAutor, post.id()).path("salvaPorMim").asBoolean()).isFalse();
        for (int i = 0; i < 2; i++)
            assertThat(http("DELETE", "/api/meals/" + post.id() + "/salvo", token, null, null).statusCode()).isEqualTo(204);
        assertThat(card(token, post.id()).path("salvaPorMim").asBoolean()).isFalse();
        assertThat(salvos(token, "meals")).containsExactly(outro.id().toString());
        meals.excluir(autor.id(), outro.id());
        assertThat(salvos(token, "meals")).isEmpty();
        assertThat(http("PUT", "/api/meals/" + outro.id() + "/salvo", token, null, null).statusCode()).isEqualTo(404);
        assertThat(http("PUT", "/api/meals/" + UUID.randomUUID() + "/salvo", token, null, null).statusCode()).isEqualTo(404);
    }

    @Test
    void salvosDePostsPaginamPorCursorSemRepetir() throws Exception {
        var leitor = conta();
        var autor = conta();
        String token = auth.login(new LoginRequest(leitor.username(), SENHA)).token();
        List<String> esperados = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            var post = publicar(autor.id(), "4");
            esperados.add(post.id().toString());
            http("PUT", "/api/meals/" + post.id() + "/salvo", token, null, null);
        }
        List<String> vistos = new ArrayList<>();
        String cursor = null;
        do {
            var resposta = http("GET", "/api/eu/salvos/meals?limite=1" + (cursor == null ? "" : "&cursor=" + cursor), token, null, null);
            assertThat(resposta.statusCode()).isEqualTo(200);
            var pagina = json.readTree(resposta.body());
            pagina.path("itens").forEach(item -> vistos.add(item.path("id").asString()));
            cursor = pagina.path("proximoCursor").isNull() ? null : pagina.path("proximoCursor").asString();
        } while (cursor != null);
        assertThat(vistos).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(esperados);
    }

    @Test
    void salvarRestauranteMostraCapaNotaEContagemESalvoPorMim() throws Exception {
        var leitor = conta();
        var autor = conta();
        String token = auth.login(new LoginRequest(leitor.username(), SENHA)).token();
        String tokenAutor = auth.login(new LoginRequest(autor.username(), SENHA)).token();
        UUID foto = fotosAprovadas(autor.id(), 1).getFirst();
        assertThat(http("POST", "/api/meals", tokenAutor, json.writeValueAsString(pedidoPorPrato(null,
                List.of(prato(null, "Prato", "4.5", foto)))), "rest-salvo").statusCode()).isEqualTo(201);
        assertThat(http("GET", "/api/restaurantes/" + restaurante, token, null, null).body()).contains("\"salvoPorMim\":false");
        for (int i = 0; i < 2; i++)
            assertThat(http("PUT", "/api/restaurantes/" + restaurante + "/salvo", token, null, null).statusCode()).isEqualTo(204);
        assertThat(json.readTree(http("GET", "/api/restaurantes/" + restaurante, token, null, null).body()).path("salvoPorMim").asBoolean()).isTrue();
        var item = json.readTree(http("GET", "/api/eu/salvos/restaurantes", token, null, null).body()).path("itens").get(0);
        assertThat(item.path("restaurante").path("id").asString()).isEqualTo(restaurante.toString());
        assertThat(item.path("capa").path("id").asString()).isEqualTo(foto.toString());
        assertThat(item.path("notaMedia").decimalValue()).isEqualByComparingTo("4.5");
        assertThat(item.path("quantidadeAvaliacoes").asLong()).isEqualTo(1);
        for (int i = 0; i < 2; i++)
            assertThat(http("DELETE", "/api/restaurantes/" + restaurante + "/salvo", token, null, null).statusCode()).isEqualTo(204);
        assertThat(json.readTree(http("GET", "/api/eu/salvos/restaurantes", token, null, null).body()).path("itens").isEmpty()).isTrue();
        assertThat(http("PUT", "/api/restaurantes/" + UUID.randomUUID() + "/salvo", token, null, null).statusCode()).isEqualTo(404);
    }

    @Test
    void criarListaComPostsERestaurantesEVerComoDonoEComoOutraPessoa() throws Exception {
        // Eatlist (01/12): título até 40, descrição até 150; itens na ordem; lista pública pelo id; criação idempotente.
        var dona = conta();
        var leitor = conta();
        String token = auth.login(new LoginRequest(dona.username(), SENHA)).token();
        String tokenLeitor = auth.login(new LoginRequest(leitor.username(), SENHA)).token();
        var primeiro = publicar(dona.id(), "4");
        var segundo = publicar(leitor.id(), "5");
        var corpo = Map.of("titulo", "  Para levar visita  ", "descricao", "Os melhores de São Luís",
                "mealIds", List.of(segundo.id(), primeiro.id()), "restauranteIds", List.of(restaurante));
        var criada = http("POST", "/api/listas", token, json.writeValueAsString(corpo), "lista-1");
        assertThat(criada.statusCode()).isEqualTo(201);
        var lista = json.readTree(criada.body());
        String id = lista.path("id").asString();
        assertThat(lista.path("titulo").asString()).isEqualTo("Para levar visita");
        assertThat(lista.path("minha").asBoolean()).isTrue();
        assertThat(lista.path("dono").path("id").asString()).isEqualTo(dona.id().toString());
        assertThat(texto(lista.path("meals"), "id")).containsExactly(segundo.id().toString(), primeiro.id().toString());
        assertThat(lista.path("restaurantes").get(0).path("restaurante").path("id").asString()).isEqualTo(restaurante.toString());
        assertThat(lista.path("restaurantes").get(0).path("quantidadeAvaliacoes").asLong()).isEqualTo(2);
        // Repetir com a mesma chave devolve a mesma lista; outro conteúdo com a mesma chave é conflito.
        assertThat(json.readTree(http("POST", "/api/listas", token, json.writeValueAsString(corpo), "lista-1").body()).path("id").asString()).isEqualTo(id);
        assertThat(http("POST", "/api/listas", token, json.writeValueAsString(Map.of("titulo", "Outra")), "lista-1").statusCode()).isEqualTo(409);
        // Outra pessoa vê a lista, mas não é dela.
        var vista = json.readTree(http("GET", "/api/listas/" + id, tokenLeitor, null, null).body());
        assertThat(vista.path("minha").asBoolean()).isFalse();
        assertThat(vista.path("meals").size()).isEqualTo(2);
        assertThat(http("GET", "/api/listas/" + UUID.randomUUID(), tokenLeitor, null, null).statusCode()).isEqualTo(404);
        // Validação.
        assertThat(http("POST", "/api/listas", token, json.writeValueAsString(Map.of("titulo", "   ")), "lista-2").statusCode()).isEqualTo(400);
        assertThat(http("POST", "/api/listas", token, json.writeValueAsString(Map.of("titulo", "x".repeat(41))), "lista-3").statusCode()).isEqualTo(400);
        assertThat(http("POST", "/api/listas", token, json.writeValueAsString(Map.of("titulo", "Ok", "descricao", "d".repeat(151))), "lista-4").statusCode()).isEqualTo(400);
        assertThat(http("POST", "/api/listas", token, json.writeValueAsString(Map.of("titulo", "Ok", "mealIds", List.of(UUID.randomUUID()))), "lista-5").statusCode()).isEqualTo(400);
    }

    @Test
    void soADonaAdicionaItensRepetidosSaoIgnoradosEPostExcluidoSome() throws Exception {
        var dona = conta();
        var outra = conta();
        String token = auth.login(new LoginRequest(dona.username(), SENHA)).token();
        String tokenOutra = auth.login(new LoginRequest(outra.username(), SENHA)).token();
        var a = publicar(dona.id(), "4");
        var b = publicar(dona.id(), "3");
        String id = json.readTree(http("POST", "/api/listas", token, json.writeValueAsString(Map.of("titulo", "Minha", "mealIds", List.of(a.id()))), "itens-1").body()).path("id").asString();
        var itens = json.writeValueAsString(Map.of("mealIds", List.of(a.id(), b.id()), "restauranteIds", List.of(restaurante)));
        // Lista de outra pessoa: 403 (checagem de posse no servidor, contra IDOR).
        assertThat(http("POST", "/api/listas/" + id + "/itens", tokenOutra, itens, null).statusCode()).isEqualTo(403);
        assertThat(http("POST", "/api/listas/" + UUID.randomUUID() + "/itens", token, itens, null).statusCode()).isEqualTo(404);
        var atualizada = http("POST", "/api/listas/" + id + "/itens", token, itens, null);
        assertThat(atualizada.statusCode()).isEqualTo(200);
        assertThat(texto(json.readTree(atualizada.body()).path("meals"), "id")).containsExactly(a.id().toString(), b.id().toString());
        assertThat(json.readTree(atualizada.body()).path("restaurantes").size()).isEqualTo(1);
        meals.excluir(dona.id(), a.id());
        assertThat(texto(json.readTree(http("GET", "/api/listas/" + id, token, null, null).body()).path("meals"), "id")).containsExactly(b.id().toString());
    }

    @Test
    void minhasListasTrazemContagensEAteQuatroFotosAprovadasDosItens() throws Exception {
        var dona = conta();
        String token = auth.login(new LoginRequest(dona.username(), SENHA)).token();
        var fotosOk = fotosAprovadas(dona.id(), 4);
        List<UUID> posts = new ArrayList<>();
        for (int i = 0; i < 4; i++)
            posts.add(UUID.fromString(json.readTree(http("POST", "/api/meals", token, json.writeValueAsString(pedidoPorPrato(null,
                    List.of(prato(null, "Prato " + i, "4", fotosOk.get(i))))), "capa-" + i).body()).path("id").asString()));
        var semFotoAprovada = publicar(dona.id(), "3");
        var itens = new ArrayList<>(List.of(semFotoAprovada.id()));
        itens.addAll(posts);
        http("POST", "/api/listas", token, json.writeValueAsString(Map.of("titulo", "Com fotos", "mealIds", itens,
                "restauranteIds", List.of(restaurante))), "capa-lista");
        var linha = json.readTree(http("GET", "/api/eu/listas", token, null, null).body()).path("itens").get(0);
        assertThat(linha.path("quantidadeMeals").asLong()).isEqualTo(5);
        assertThat(linha.path("quantidadeRestaurantes").asLong()).isEqualTo(1);
        // O post sem foto aprovada é pulado; vêm as 4 primeiras aprovadas, na ordem dos itens.
        assertThat(texto(linha.path("fotos"), "id")).containsExactly(fotosOk.stream().map(UUID::toString).toArray(String[]::new));
    }

    @Test
    void salvarListaDeOutraPessoaEVerEmMinhasListas() throws Exception {
        var dona = conta();
        var leitor = conta();
        String token = auth.login(new LoginRequest(dona.username(), SENHA)).token();
        String tokenLeitor = auth.login(new LoginRequest(leitor.username(), SENHA)).token();
        var post = publicar(dona.id(), "4");
        String id = json.readTree(http("POST", "/api/listas", token, json.writeValueAsString(Map.of("titulo", "Dela", "mealIds", List.of(post.id()))), "salva-1").body()).path("id").asString();
        String minhaId = json.readTree(http("POST", "/api/listas", tokenLeitor, json.writeValueAsString(Map.of("titulo", "Minha")), "salva-2").body()).path("id").asString();
        for (int i = 0; i < 2; i++)
            assertThat(http("PUT", "/api/listas/" + id + "/salva", tokenLeitor, null, null).statusCode()).isEqualTo(204);
        assertThat(json.readTree(http("GET", "/api/listas/" + id, tokenLeitor, null, null).body()).path("salvaPorMim").asBoolean()).isTrue();
        var minhas = json.readTree(http("GET", "/api/eu/listas", tokenLeitor, null, null).body()).path("itens");
        assertThat(texto(minhas, "id")).containsExactlyInAnyOrder(minhaId, id);
        for (var item : minhas) {
            if (item.path("id").asString().equals(id)) {
                assertThat(item.path("minha").asBoolean()).isFalse();
                assertThat(item.path("quantidadeMeals").asLong()).isEqualTo(1);
                assertThat(item.path("quantidadeRestaurantes").asLong()).isZero();
            }
        }
        // Salvar a própria lista não faz sentido: ela já está em "minhas listas".
        assertThat(http("PUT", "/api/listas/" + minhaId + "/salva", tokenLeitor, null, null).statusCode()).isEqualTo(400);
        for (int i = 0; i < 2; i++)
            assertThat(http("DELETE", "/api/listas/" + id + "/salva", tokenLeitor, null, null).statusCode()).isEqualTo(204);
        assertThat(texto(json.readTree(http("GET", "/api/eu/listas", tokenLeitor, null, null).body()).path("itens"), "id")).containsExactly(minhaId);
        // A dona não vê as listas salvas de outra pessoa.
        assertThat(texto(json.readTree(http("GET", "/api/eu/listas", token, null, null).body()).path("itens"), "id")).containsExactly(id);
    }

    @Test
    void capaQuadradaDaListaSoPelaDonaSubstituiAAnteriorEEPublica() throws Exception {
        // Capa própria da lista (01/12): foto 1:1, mesma moderação; só a dona troca; a nova tira a anterior.
        var dona = conta();
        var outra = conta();
        String token = auth.login(new LoginRequest(dona.username(), SENHA)).token();
        String tokenOutra = auth.login(new LoginRequest(outra.username(), SENHA)).token();
        var criada = json.readTree(http("POST", "/api/listas", token, json.writeValueAsString(Map.of("titulo", "Com capa")), "capa-propria").body());
        String id = criada.path("id").asString();
        assertThat(criada.path("capa").isNull()).isTrue();
        String rota = "/api/listas/" + id + "/capa";
        byte[] quadrada = gerarJpegTeste(800, 800, Color.ORANGE);
        assertThat(httpMultipart(rota, tokenOutra, quadrada).statusCode()).isEqualTo(403);
        assertThat(httpMultipart("/api/listas/" + UUID.randomUUID() + "/capa", token, quadrada).statusCode()).isEqualTo(404);
        assertThat(httpMultipart(rota, token, JPEG_TESTE).statusCode()).isEqualTo(400);
        assertThat(httpMultipart(rota, token, gerarJpegTeste(500, 500, Color.ORANGE)).statusCode()).isEqualTo(400);

        var primeira = httpMultipart(rota, token, quadrada);
        assertThat(primeira.statusCode()).isEqualTo(201);
        UUID primeiraId = UUID.fromString(json.readTree(primeira.body()).path("id").asString());
        var segunda = httpMultipart(rota, token, gerarJpegTeste(1200, 1200, Color.GREEN));
        assertThat(segunda.statusCode()).isEqualTo(201);
        UUID segundaId = UUID.fromString(json.readTree(segunda.body()).path("id").asString());
        processarFilaAte(segundaId);

        var capa = json.readTree(http("GET", "/api/listas/" + id, tokenOutra, null, null).body()).path("capa");
        assertThat(capa.path("id").asString()).isEqualTo(segundaId.toString());
        assertThat(capa.path("largura").asInt()).isEqualTo(1080);
        assertThat(capa.path("altura").asInt()).isEqualTo(1080);
        var linha = json.readTree(http("GET", "/api/eu/listas", token, null, null).body()).path("itens").get(0);
        assertThat(linha.path("capa").path("id").asString()).isEqualTo(segundaId.toString());
        // Aprovada é pública (o <Image> carrega sem token); a anterior saiu.
        var miniatura = httpBytes("/api/fotos/" + segundaId + "/miniatura", null);
        assertThat(miniatura.statusCode()).isEqualTo(200);
        var imagem = ImageIO.read(new java.io.ByteArrayInputStream(miniatura.body()));
        assertThat(imagem.getWidth()).isEqualTo(360);
        assertThat(imagem.getHeight()).isEqualTo(360);
        assertThat(httpBytes("/api/fotos/" + primeiraId + "/conteudo", null).statusCode()).isEqualTo(404);
    }

    @Test
    void explorarComLocalizacaoTrazEmAltaDaRegiaoRestaurantesEPessoasParaSeguir() throws Exception {
        // Explorar (01/12): "em alta" = posts dos últimos 7 dias num raio de 20 km, por 2 × curtidas + comentários.
        // Coordenadas isoladas (-10, -50): nenhum outro teste publica perto daqui.
        var leitor = conta();
        var autorA = conta();
        var autorB = conta();
        var seguido = conta();
        var autorLonge = conta();
        String tokenLeitor = auth.login(new LoginRequest(leitor.username(), SENHA)).token();
        String tokenA = auth.login(new LoginRequest(autorA.username(), SENHA)).token();
        String tokenB = auth.login(new LoginRequest(autorB.username(), SENHA)).token();
        String tokenSeguido = auth.login(new LoginRequest(seguido.username(), SENHA)).token();
        UUID perto = restauranteEm(-10.0, -50.0);
        UUID perto2 = restauranteEm(-10.1, -50.0);   // ~11 km
        UUID longe = restauranteEm(-10.5, -50.0);    // ~55 km
        clock.agora = AGORA.minus(Duration.ofDays(8));
        restaurante = perto;
        var velho = publicar(autorB.id(), "5");
        clock.agora = AGORA;
        var a = publicar(autorA.id(), "4");
        var c = publicar(seguido.id(), "5");
        restaurante = perto2;
        var b = publicar(autorB.id(), "4");
        restaurante = longe;
        var x = publicar(autorLonge.id(), "5");
        for (String token : List.of(tokenLeitor, tokenB))
            http("PUT", "/api/meals/" + a.id() + "/curtida", token, null, null);
        http("PUT", "/api/meals/" + b.id() + "/curtida", tokenLeitor, null, null);
        http("POST", "/api/meals/" + b.id() + "/comentarios", tokenA, "{\"texto\":\"Bom demais\"}", "explorar-c1");
        for (String token : List.of(tokenLeitor, tokenA, tokenB, tokenSeguido)) {
            http("PUT", "/api/meals/" + x.id() + "/curtida", token, null, null);
            http("PUT", "/api/meals/" + velho.id() + "/curtida", token, null, null);
        }
        seguimentos.seguir(leitor.id(), seguido.id());

        var resposta = http("GET", "/api/explorar?lat=-10.0&lon=-50.0", tokenLeitor, null, null);
        assertThat(resposta.statusCode()).isEqualTo(200);
        var corpo = json.readTree(resposta.body());
        assertThat(corpo.path("regiao").isNull()).isTrue();
        // Semana primeiro: a (2 curtidas = 4) > b (1 curtida + 1 comentário = 3) > c (0). Depois, para completar até 20,
        // os mais antigos da região (como o trending do app): o velho vem no fim mesmo com 4 curtidas. Longe fica fora.
        assertThat(texto(corpo.path("emAlta"), "id"))
                .containsExactly(a.id().toString(), b.id().toString(), c.id().toString(), velho.id().toString());
        List<String> restaurantesEmAlta = new ArrayList<>();
        corpo.path("restaurantesEmAlta").forEach(r -> restaurantesEmAlta.add(r.path("restaurante").path("id").asString()));
        assertThat(restaurantesEmAlta).containsExactly(perto.toString(), perto2.toString());
        // Quem mais publicou na região (b e o post velho contam), que eu não sigo, sem mim.
        assertThat(texto(corpo.path("pessoasParaSeguir"), "id")).containsExactly(autorB.id().toString(), autorA.id().toString());
    }

    @Test
    void explorarSemLocalizacaoUsaARegiaoDosMeusPostsOuOGeralEValidaCoordenadas() throws Exception {
        var eu = conta();
        var vizinho = conta();
        var distante = conta();
        var novato = conta();
        String token = auth.login(new LoginRequest(eu.username(), SENHA)).token();
        String tokenNovato = auth.login(new LoginRequest(novato.username(), SENHA)).token();
        for (String consulta : List.of("lat=91&lon=-50", "lat=-10&lon=-181", "lat=NaN&lon=-50", "lat=-10", "lon=-50", "lat=abc&lon=1"))
            assertThat(http("GET", "/api/explorar?" + consulta, token, null, null).statusCode()).as(consulta).isEqualTo(400);
        assertThat(http("GET", "/api/explorar", null, null, null).statusCode()).isEqualTo(401);
        // Sem lat/lon: a região é o centro dos restaurantes onde eu já publiquei (-20, -60).
        restaurante = restauranteEm(-20.0, -60.0);
        publicar(eu.id(), "4");
        restaurante = restauranteEm(-20.05, -60.0);
        var doVizinho = publicar(vizinho.id(), "4");
        restaurante = restauranteEm(-20.5, -60.0);
        var longe = publicar(distante.id(), "5");
        var meu = texto(json.readTree(http("GET", "/api/explorar", token, null, null).body()).path("emAlta"), "id");
        assertThat(meu).contains(doVizinho.id().toString()).doesNotContain(longe.id().toString());
        // Sem posts e sem localização: o geral (nunca vazio quando há posts), sem rótulo de região.
        var geral = json.readTree(http("GET", "/api/explorar", tokenNovato, null, null).body());
        assertThat(geral.path("emAlta").isEmpty()).isFalse();
        assertThat(geral.path("regiao").isNull()).isTrue();
        // Rótulo pelo bairro mais próximo do ponto (V15), quando há posts na região.
        restaurante = restauranteEm(-2.5360356, -44.2687864);
        publicar(vizinho.id(), "4");
        var bairro = json.readTree(http("GET", "/api/explorar?lat=-2.5360356&lon=-44.2687864", tokenNovato, null, null).body());
        assertThat(bairro.path("regiao").asString()).isEqualTo("Alemanha e arredores");
    }

    @Test
    void buscaNoServidorAchaPratosRestaurantesEPessoasSemAcentoNemMaiusculaPeloRankDoApp() throws Exception {
        // Busca do Explorar (01/12), igual a matchRank do app: 0 começa com o termo, 1 alguma palavra começa, 2 no meio.
        String t = "zq" + (UUID.randomUUID().toString() + UUID.randomUUID()).replaceAll("[^a-f]", "").substring(0, 5);
        var autor = conta();
        var leitor = conta();
        String token = auth.login(new LoginRequest(leitor.username(), SENHA)).token();
        var noMeio = publicarPrato(autor.id(), "Caldoabc" + t);
        clock.agora = AGORA.plusSeconds(60);
        var palavra = publicarPrato(autor.id(), "Caldo " + t + " da casa");
        var comeco = publicarPrato(autor.id(), t + " frito");
        var excluida = publicarPrato(autor.id(), t + " excluído");
        meals.excluir(autor.id(), excluida.id());
        UUID cafe = restauranteComNome("Café " + t, "cafe " + t, "ATIVO");
        UUID bar = restauranteComNome("Bar do " + t.toUpperCase(), "bar do " + t, "ATIVO");
        restauranteComNome("Café " + t + " Fechado", "cafe " + t + " fechado", "REJEITADO");
        var maria = conta();
        var comUsername = conta();
        jdbc.update("update usuarios set nome = ? where id = ?", "Maria " + t.toUpperCase(), maria.id());
        jdbc.update("update usuarios set username = ? where id = ?", t + "_chef", comUsername.id());

        var resposta = http("GET", "/api/busca?q=" + t.toUpperCase(), token, null, null);
        assertThat(resposta.statusCode()).isEqualTo(200);
        var corpo = json.readTree(resposta.body());
        assertThat(texto(corpo.path("pratos"), "id"))
                .containsExactly(comeco.id().toString(), palavra.id().toString(), noMeio.id().toString());
        List<String> restaurantes = new ArrayList<>();
        corpo.path("restaurantes").forEach(r -> restaurantes.add(r.path("restaurante").path("id").asString()));
        assertThat(restaurantes).containsExactly(bar.toString(), cafe.toString());
        assertThat(texto(corpo.path("pessoas"), "id")).containsExactly(comUsername.id().toString(), maria.id().toString());
        // Sem acento, com maiúscula e com @ no começo (como o app).
        var semAcento = json.readTree(http("GET", "/api/busca?q=CAFE%20" + t, token, null, null).body());
        restaurantes.clear();
        semAcento.path("restaurantes").forEach(r -> restaurantes.add(r.path("restaurante").path("id").asString()));
        assertThat(restaurantes).containsExactly(cafe.toString());
        var comArroba = json.readTree(http("GET", "/api/busca?q=%40" + t + "_ch", token, null, null).body());
        assertThat(texto(comArroba.path("pessoas"), "id")).containsExactly(comUsername.id().toString());
        // Validação: termo curto ou vazio → 400; sem login → 401.
        for (String q : List.of("a", "%20%20", "%40", "!!"))
            assertThat(http("GET", "/api/busca?q=" + q, token, null, null).statusCode()).as(q).isEqualTo(400);
        assertThat(http("GET", "/api/busca?q=" + "a".repeat(101), token, null, null).statusCode()).isEqualTo(400);
        assertThat(http("GET", "/api/busca?q=" + t, null, null, null).statusCode()).isEqualTo(401);
    }

    @Test
    void perfilDizSeEuSigoAPessoaERestauranteContaPratosAvaliados() throws Exception {
        // Fase 5b: o app mostra "Seguir"/"Seguindo" no perfil e "N avaliações · M pratos avaliados" no restaurante.
        var autor = conta();
        var leitor = conta();
        String token = auth.login(new LoginRequest(leitor.username(), SENHA)).token();
        String perfil = "/api/usuarios/" + autor.id();
        assertThat(json.readTree(http("GET", perfil, token, null, null).body()).path("seguidoPorMim").asBoolean()).isFalse();
        assertThat(http("PUT", perfil + "/seguimento", token, null, null).statusCode()).isEqualTo(204);
        assertThat(json.readTree(http("GET", perfil, token, null, null).body()).path("seguidoPorMim").asBoolean()).isTrue();
        assertThat(json.readTree(http("GET", "/api/usuarios/" + leitor.id(), token, null, null).body()).path("seguidoPorMim").asBoolean()).isFalse();

        publicar(autor.id(), "4", "3");
        publicar(leitor.id(), "5");
        var excluida = publicar(leitor.id(), "2", "2");
        meals.excluir(leitor.id(), excluida.id());
        var lugar = json.readTree(http("GET", "/api/restaurantes/" + restaurante, token, null, null).body());
        assertThat(lugar.path("quantidadeAvaliacoes").asLong()).isEqualTo(2);
        assertThat(lugar.path("quantidadePratos").asLong()).isEqualTo(3);
    }

    @Test
    void postsDoRestauranteNasTresOrdensDaTelaComCursor() throws Exception {
        // Filtros do restaurante: mais recentes, mais antigas, mais curtidas (empate: a mais recente), em páginas.
        var autor = conta();
        var fas = List.of(conta(), conta(), conta());
        clock.agora = AGORA.minus(Duration.ofHours(3));
        var velha = publicar(autor.id(), "4");
        clock.agora = AGORA.minus(Duration.ofHours(2));
        var meio = publicar(autor.id(), "4");
        clock.agora = AGORA.minus(Duration.ofHours(1));
        var nova = publicar(autor.id(), "4");
        clock.agora = AGORA;
        String token = auth.login(new LoginRequest(autor.username(), SENHA)).token();
        for (var fa : fas) {
            String t = auth.login(new LoginRequest(fa.username(), SENHA)).token();
            http("PUT", "/api/meals/" + meio.id() + "/curtida", t, null, null);
        }
        http("PUT", "/api/meals/" + velha.id() + "/curtida", auth.login(new LoginRequest(fas.getFirst().username(), SENHA)).token(), null, null);
        String base = "/api/restaurantes/" + restaurante + "/meals?limite=2";
        Map<String, List<String>> esperado = Map.of(
                "", List.of(nova.id().toString(), meio.id().toString(), velha.id().toString()),
                "&ordem=RECENTES", List.of(nova.id().toString(), meio.id().toString(), velha.id().toString()),
                "&ordem=ANTIGAS", List.of(velha.id().toString(), meio.id().toString(), nova.id().toString()),
                "&ordem=CURTIDAS", List.of(meio.id().toString(), velha.id().toString(), nova.id().toString()));
        for (var caso : esperado.entrySet()) {
            var primeira = json.readTree(http("GET", base + caso.getKey(), token, null, null).body());
            String cursor = primeira.path("proximoCursor").asString();
            var segunda = json.readTree(http("GET", base + caso.getKey() + "&cursor=" + cursor, token, null, null).body());
            List<String> ids = new ArrayList<>(texto(primeira.path("itens"), "id"));
            ids.addAll(texto(segunda.path("itens"), "id"));
            assertThat(ids).as(caso.getKey()).containsExactlyElementsOf(caso.getValue());
            assertThat(segunda.path("proximoCursor").isNull()).as(caso.getKey()).isTrue();
        }
        // Ordem desconhecida ou cursor de outra ordem: 400.
        assertThat(http("GET", base + "&ordem=NOTA", token, null, null).statusCode()).isEqualTo(400);
        String cursorRecentes = json.readTree(http("GET", base, token, null, null).body()).path("proximoCursor").asString();
        assertThat(http("GET", base + "&ordem=CURTIDAS&cursor=" + cursorRecentes, token, null, null).statusCode()).isEqualTo(400);
    }

    @Test
    void dataDaRefeicaoNoFuturoERecusadaNaPublicacaoENaEdicao() {
        // AGORA = 19/10/2026 12:00 em São Luís.
        UUID autor = conta().id();
        var futuro = new MealRequest(restaurante, List.of(new DishRequest(null, "Prato", new BigDecimal("4"), foto(autor))),
                null, null, java.time.LocalDate.of(2026, 10, 20), null);
        assertThatThrownBy(() -> meals.publicar(autor, "futuro", futuro))
                .isInstanceOfSatisfying(RegraNegocioException.class, ex -> assertThat(ex.getMessage()).contains("futuro"));
        var hoje = meals.publicar(autor, "hoje", new MealRequest(restaurante, List.of(new DishRequest(null, "Prato", new BigDecimal("4"), foto(autor))),
                null, null, java.time.LocalDate.of(2026, 10, 19), null));
        assertThat(hoje.dataRefeicao()).isEqualTo(java.time.LocalDate.of(2026, 10, 19));
        assertThatThrownBy(() -> meals.editar(autor, hoje.id(), new MealRequest(restaurante,
                List.of(new DishRequest(hoje.dishes().getFirst().id(), "Prato", new BigDecimal("4"), fotosDa(hoje.id()).getFirst())), null, null,
                java.time.LocalDate.of(2026, 10, 25), hoje.versao())))
                .isInstanceOf(RegraNegocioException.class);
    }

    @Test
    void mediasTemPesoIgualPorMealETrocaDeRestauranteEExclusaoRefletemNaConsulta() {
        var autor = conta();
        var primeira = publicar(autor.id(), "5");
        var segunda = publicar(autor.id(), "1", "1", "1");
        assertThat(restauranteService.consultar(restaurante).notaMedia()).isEqualByComparingTo("3.00");
        UUID outro = selecionar("outro_" + UUID.randomUUID()).id();
        meals.editar(autor.id(), primeira.id(), editar(primeira, outro, "4"));
        assertThat(restauranteService.consultar(restaurante).notaMedia()).isEqualByComparingTo("1.00");
        assertThat(restauranteService.consultar(outro).notaMedia()).isEqualByComparingTo("4.00");
        meals.excluir(autor.id(), segunda.id());
        assertThat(restauranteService.consultar(restaurante).notaMedia()).isNull();
        assertThat(restauranteService.consultar(restaurante).quantidadeAvaliacoes()).isZero();
        assertThat(consultas.listar(autor.id(), null, restaurante, null, 20).itens()).isEmpty();
        assertThat(usuarios.consultar(autor.id()).quantidadeMeals()).isEqualTo(1);
    }

    @Test
    void mediaDoRestauranteNaoReutilizaOverallArredondada() {
        UUID autor = conta().id();
        publicar(autor, "0.5", "0.5", "1");
        publicar(autor, "0.5");
        assertThat(restauranteService.consultar(restaurante).notaMedia()).isEqualByComparingTo("0.58");
    }

    @Test
    void autorVersaoEIdsDeDishesSaoConferidosNaEdicao() {
        UUID autor = conta().id();
        UUID terceiro = conta().id();
        var meal = publicar(autor, "5", "4");
        var outraMeal = publicar(autor, "1");
        var edicao = editar(meal, restaurante, "3");
        assertThatThrownBy(() -> meals.editar(terceiro, meal.id(), edicao)).isInstanceOf(RegraNegocioException.class);
        assertThatThrownBy(() -> meals.excluir(terceiro, meal.id())).isInstanceOf(RegraNegocioException.class);
        var estranha = new MealRequest(restaurante, List.of(new DishRequest(outraMeal.dishes().getFirst().id(), "Prato", new BigDecimal("3"),
                fotosDa(meal.id()).getFirst())), null, null, null, meal.versao());
        assertThatThrownBy(() -> meals.editar(autor, meal.id(), estranha)).isInstanceOf(RegraNegocioException.class);
        var alterada = meals.editar(autor, meal.id(), edicao);
        assertThat(alterada.versao()).isGreaterThan(meal.versao());
        assertThat(alterada.dishes()).hasSize(1);
        assertThat(alterada.dishes().getFirst().id()).isEqualTo(meal.dishes().getFirst().id());
        assertThatThrownBy(() -> meals.editar(autor, meal.id(), edicao)).isInstanceOf(RegraNegocioException.class);
        assertThat(jdbc.queryForObject("select count(*) from dishes where meal_id = ?", Integer.class, meal.id())).isEqualTo(1);
        assertThat(totalMeals(autor)).isEqualTo(2);
    }

    @Test
    void publicaMaisDeQuatroMealsConcorrentesNoMesmoDiaSemLimite() throws Exception {
        UUID autor = conta().id();
        var resultados = paralelo(8, i -> meals.publicar(autor, "simultanea-" + i, pedido(autor, "5")).id().toString());
        assertThat(new HashSet<>(resultados)).hasSize(8);
        assertThat(totalMeals(autor)).isEqualTo(8);
        UUID id = UUID.fromString(resultados.getFirst());
        meals.excluir(autor, id);
        assertThat(publicar(autor, "1")).isNotNull();
        assertThat(totalMeals(autor)).isEqualTo(9);
    }

    @Test
    void repeticoesSimultaneasPublicamUmaUnicaMeal() throws Exception {
        UUID autor = conta().id();
        var pedido = pedido(autor, "4.5");
        var resultados = paralelo(6, i -> meals.publicar(autor, "mesma-chave", pedido).id().toString());
        assertThat(new HashSet<>(resultados)).hasSize(1);
        assertThat(jdbc.queryForObject("select count(*) from meals where autor_id = ?", Integer.class, autor)).isEqualTo(1);
    }

    @Test
    void dataPadraoSegueSaoPauloEMantemRefeicaoPassadaSemLimite() {
        UUID autor = conta().id();
        clock.agora = Instant.parse("2026-10-20T02:59:59Z");
        var base = pedido(autor, "5");
        for (int i = 0; i < 6; i++) {
            // Cada post usa uma foto própria: a mesma foto não entra em dois posts (T16).
            var passado = new MealRequest(restaurante, List.of(new DishRequest(null, "Prato", new BigDecimal("5"), foto(autor))),
                    null, null, LocalDate.of(2025, 1, 1), null);
            assertThat(meals.publicar(autor, "antes-" + i, passado).dataRefeicao()).isEqualTo(LocalDate.of(2025, 1, 1));
        }
        assertThat(publicar(autor, "1").dataRefeicao()).isEqualTo(LocalDate.of(2026, 10, 19));
        clock.agora = Instant.parse("2026-10-20T03:00:00Z");
        assertThat(publicar(autor, "1").dataRefeicao()).isEqualTo(LocalDate.of(2026, 10, 20));
        assertThat(totalMeals(autor)).isEqualTo(8);
    }

    @Test
    void seguimentoMudaOFeedSeguindoECompartilhamentoECursorDesempataMesmoInstante() {
        // Fase 3: a timeline saiu; o feed "Seguindo" é a rota canônica (sem os meus posts).
        UUID autor = conta().id();
        UUID seguido = conta().id();
        publicar(autor, "5");
        var externa = publicar(seguido, "3");
        publicar(seguido, "4");
        publicar(seguido, "2");
        assertThat(consultas.feed(autor, AbaFeed.SEGUINDO, null, 20).itens()).isEmpty();
        assertThatThrownBy(() -> meals.gerarLink(autor, externa.id())).isInstanceOf(RegraNegocioException.class);
        assertThatThrownBy(() -> seguimentos.seguir(autor, autor)).isInstanceOf(RegraNegocioException.class);
        seguimentos.seguir(autor, seguido);
        seguimentos.seguir(autor, seguido);
        assertThat(usuarios.consultar(seguido).seguidores()).isEqualTo(1);
        assertThat(seguimentos.listar(seguido, true, 0, 20).itens()).extracting(UsuarioResumoResponse::id).containsExactly(autor);
        assertThat(seguimentos.listar(autor, false, 0, 20).itens()).extracting(UsuarioResumoResponse::id).containsExactly(seguido);
        assertThat(meals.gerarLink(autor, externa.id()).toString()).endsWith(externa.id().toString());
        Set<UUID> vistos = new HashSet<>();
        String cursor = null;
        do {
            var pagina = consultas.feed(autor, AbaFeed.SEGUINDO, cursor, 1);
            assertThat(pagina.itens()).hasSize(1);
            assertThat(vistos.add(pagina.itens().getFirst().id())).isTrue();
            cursor = pagina.proximoCursor();
        } while (cursor != null);
        assertThat(vistos).hasSize(3);
        seguimentos.deixarDeSeguir(autor, seguido);
        assertThat(consultas.feed(autor, AbaFeed.SEGUINDO, null, 20).itens()).isEmpty();
        assertThat(usuarios.consultar(seguido).seguidores()).isZero();
    }

    @Test
    void falhaDePublicacaoNaoPersisteMealEPayloadInvalidoNaoChegaAoBanco() {
        UUID autor = conta().id();
        var base = pedido(autor, "5");
        var invalida = new MealRequest(UUID.randomUUID(), base.dishes(), null, null, null, null);
        assertThatThrownBy(() -> meals.publicar(autor, "falha", invalida)).isInstanceOf(RegraNegocioException.class);
        assertThatThrownBy(() -> publicar(autor, "0.75")).isInstanceOf(RegraNegocioException.class);
        assertThatThrownBy(() -> meals.publicar(autor, "sem-dishes", new MealRequest(restaurante, List.of(), null, null, null, null)))
                .isInstanceOf(RegraNegocioException.class);
        assertThat(totalMeals(autor)).isZero();
        assertThat(meals.publicar(autor, "falha", base)).isNotNull();
    }

    @Test
    void contratoHttpProtegeLeituraValidaEntradasEOcultaDadosPrivados() throws Exception {
        var autor = conta();
        var sessao = auth.login(new LoginRequest(autor.username(), SENHA));
        String token = sessao.token();
        assertThat(http("GET", "/actuator/health", null, null, null).statusCode()).isEqualTo(200);
        assertThat(http("GET", "/api/restaurantes", null, null, null).statusCode()).isEqualTo(401);
        var perfil = http("GET", "/api/usuarios/" + autor.id(), token, null, null);
        assertThat(perfil.statusCode()).isEqualTo(200);
        assertThat(perfil.body()).doesNotContain("email", "celular", "senha", "token");
        assertThat(http("GET", "/api/usuarios/me", token, null, null).body()).contains(autor.email());
        assertThat(http("GET", "/api/feed?aba=SEGUINDO&limite=999", token, null, null).statusCode()).isEqualTo(400);
        assertThat(http("GET", "/api/feed?aba=SEGUINDO&cursor=invalido", token, null, null).statusCode()).isEqualTo(400);
        String corpo = json.writeValueAsString(pedido(autor.id(), "5"));
        assertThat(http("POST", "/api/meals", token, corpo, null).statusCode()).isEqualTo(400);
        assertThat(http("POST", "/api/meals", token, corpo.substring(0, corpo.length() - 1) + ",\"autorId\":\"" + autor.id() + "\"}", "fraude").statusCode()).isEqualTo(400);
        var post = http("POST", "/api/meals", token, corpo, "http-1");
        assertThat(post.statusCode()).isEqualTo(201);
        JsonNode node = json.readTree(post.body());
        assertThat(node.path("autor").path("id").asString()).isEqualTo(autor.id().toString());
        assertThat(http("GET", "/api/meals/" + node.path("id").asString(), token, null, null).statusCode()).isEqualTo(200);
        assertThat(http("POST", "/api/auth/logout", token, null, null).statusCode()).isEqualTo(204);
        assertThat(http("GET", "/api/usuarios/me", token, null, null).statusCode()).isEqualTo(401);
    }

    @Test
    void edicoesConcorrentesNaoSobrescrevemVersaoDoOutroAutor() throws Exception {
        UUID autor = conta().id();
        var meal = publicar(autor, "5");
        var resultados = paralelo(2, i -> {
            try { meals.editar(autor, meal.id(), editar(meal, restaurante, i == 0 ? "1" : "2")); return "salva"; }
            catch (RegraNegocioException | org.springframework.dao.OptimisticLockingFailureException ex) { return "conflito"; }
        });
        assertThat(resultados).containsExactlyInAnyOrder("salva", "conflito");
        assertThat(consultas.consultar(autor, meal.id()).versao()).isEqualTo(meal.versao() + 1);
    }

    @Test
    void edicaoReordenaDishesPreservaIdsEAdicionaNovo() {
        UUID autor = conta().id();
        var meal = publicar(autor, "5", "4");
        var primeiro = meal.dishes().getFirst();
        var segundo = meal.dishes().getLast();
        var request = new MealRequest(restaurante, List.of(
                new DishRequest(segundo.id(), segundo.nome(), segundo.nota(), fotoDoPrato(segundo.id())),
                new DishRequest(null, "Novo", new BigDecimal("3"), foto(autor)),
                new DishRequest(primeiro.id(), primeiro.nome(), primeiro.nota(), fotoDoPrato(primeiro.id()))), null, null, null, meal.versao());
        meals.editar(autor, meal.id(), request);
        var persistida = consultas.consultar(autor, meal.id());
        assertThat(persistida.dishes()).hasSize(3);
        assertThat(persistida.dishes().getFirst().id()).isEqualTo(segundo.id());
        assertThat(persistida.dishes().get(1).nome()).isEqualTo("Novo");
        assertThat(persistida.dishes().getLast().id()).isEqualTo(primeiro.id());
    }

    @Test
    void httpCadastroLoginAtualizacaoEAutorizacaoEntreContas() throws Exception {
        String nome = "http_" + UUID.randomUUID().toString().substring(0, 8);
        var cadastro = new CadastroRequest(nome, nome + "@example.test", NOME_TESTE, SENHA);
        assertThat(http("POST", "/api/auth/cadastro", null,
                json.writeValueAsString(new CadastroRequest(nome, "invalido", "1", "curta")), null).statusCode()).isEqualTo(400);
        var criada = http("POST", "/api/auth/cadastro", null, json.writeValueAsString(cadastro), null);
        assertThat(criada.statusCode()).isEqualTo(201);
        UUID autor = UUID.fromString(json.readTree(criada.body()).path("id").asString());
        var login = http("POST", "/api/auth/login", null, json.writeValueAsString(new LoginRequest(nome, SENHA)), null);
        assertThat(login.statusCode()).isEqualTo(200);
        assertThat(login.headers().firstValue("Cache-Control")).hasValue("no-store");
        String token = json.readTree(login.body()).path("token").asString();
        var atualizado = http("PUT", "/api/usuarios/me", token,
                json.writeValueAsString(new AtualizarContaRequest(nome, "novo_" + nome + "@example.test", "Nome novo", null)), null);
        assertThat(atualizado.statusCode()).isEqualTo(200);
        var meal = publicar(autor, "5");
        var terceiro = conta();
        String tokenTerceiro = auth.login(new LoginRequest(terceiro.username(), SENHA)).token();
        assertThat(http("PUT", "/api/meals/" + meal.id(), tokenTerceiro, json.writeValueAsString(editar(meal, restaurante, "1")), null).statusCode()).isEqualTo(403);
        assertThat(http("DELETE", "/api/meals/" + meal.id(), tokenTerceiro, null, null).statusCode()).isEqualTo(403);
        String modalidadeInvalida = json.writeValueAsString(pedido(autor, "5")).replace("\"modalidade\":null", "\"modalidade\":\"INVALIDA\"");
        assertThat(http("POST", "/api/meals", token, modalidadeInvalida, "enum-invalido").statusCode()).isEqualTo(400);
        assertThat(http("POST", "/api/meals", token, "{}", "vazio").statusCode()).isEqualTo(400);
    }

    @Test
    void referenciaLegadaPermaneceUnicaESnapshotNaoPersisteDadosGoogle() throws Exception {
        String placeId = "concorrente_" + UUID.randomUUID();
        var ids = paralelo(6, i -> selecionar(placeId).id().toString());
        assertThat(new HashSet<>(ids)).hasSize(1);
        assertThat(jdbc.queryForObject("select count(*) from restaurantes where google_place_id = ?", Integer.class, placeId)).isEqualTo(1);
        restaurante = UUID.fromString(ids.getFirst());
        assertThat(selecionar(placeId).id()).isEqualTo(restaurante);
        assertThat(jdbc.queryForMap("select nome, endereco from restaurantes where id = ?", restaurante).values()).containsOnlyNulls();
        UUID autor = conta().id();
        int chamadas = places.chamadas.get();
        var pedido = pedido(autor, "5");
        var meal = meals.publicar(autor, "snapshot-limpo", pedido);
        var repetida = meals.publicar(autor, "snapshot-limpo", pedido);
        assertThat(repetida).isEqualTo(meal);
        assertThat(places.chamadas.get()).isEqualTo(chamadas);
        // Card único: o restaurante vai pelo id do catálogo; nada do Google (nem o placeId) sai na Meal.
        assertThat(json.writeValueAsString(repetida)).contains(restaurante.toString())
                .doesNotContain(placeId, "Nome externo", "Endereço externo", "googleMapsUri", "atribuicoes", "Provedor de teste");
    }

    @Test
    void perfilNuncaConsultaGoogleEMontaLinkDoMapsSemCobranca() {
        // Referência antiga só com place_id: o perfil não busca nome nem endereço no Google.
        int antes = places.chamadas.get();
        var semNome = restauranteService.consultar(restaurante);
        assertThat(places.chamadas.get()).isEqualTo(antes);
        assertThat(semNome.nome()).isNull();
        assertThat(semNome.dadosExternosDisponiveis()).isFalse();
        assertThat(semNome.atribuicoes()).isEmpty();
        assertThat(semNome.atribuicaoGoogleMaps()).isNull();
        assertThat(semNome.googleMapsUri()).hasToString("https://www.google.com/maps/search/?api=1&query=restaurante&query_place_id="
                + semNome.googlePlaceId());

        jdbc.update("update restaurantes set nome = 'Coisas do Pará', nome_normalizado = 'coisas do para' where id = ?", restaurante);
        assertThat(restauranteService.consultar(restaurante).googleMapsUri()).hasToString(
                "https://www.google.com/maps/search/?api=1&query=Coisas%20do%20Par%C3%A1&query_place_id=" + semNome.googlePlaceId());

        places.falhar = true;
        var proprio = cadastros.cadastrar(conta().id(), "maps-" + UUID.randomUUID(), new CadastroRestauranteRequest(
                "Cantinho " + UUID.randomUUID(), -2.5048, -44.2462, CategoriaRestaurante.RESTAURANTE, null, null, Set.of()));
        var perfilProprio = restauranteService.consultar(proprio.restaurante().id());
        assertThat(perfilProprio.googleMapsUri()).hasToString("https://www.google.com/maps/search/?api=1&query=-2.5048%2C-44.2462");
        assertThat(places.chamadas.get()).isEqualTo(antes);
    }

    @Test
    void perfilInformaDataDaUltimaAvaliacaoAtiva() {
        assertThat(restauranteService.consultar(restaurante).ultimaAvaliacaoEm()).isNull();
        UUID autor = conta().id();
        var primeira = publicar(autor, "4");
        clock.agora = AGORA.plusSeconds(3600);
        var segunda = publicar(autor, "5");
        assertThat(restauranteService.consultar(restaurante).ultimaAvaliacaoEm()).isEqualTo(segunda.publicadaEm());
        meals.excluir(autor, segunda.id());
        assertThat(restauranteService.consultar(restaurante).ultimaAvaliacaoEm()).isEqualTo(primeira.publicadaEm());
    }

    @Test
    void tipoInvalidoEFalhaExternaNaoCriamReferenciaNemImpedemDadosLocais() {
        long antes = restaurantes.count();
        var autorCadastro = conta().id();
        assertThatThrownBy(() -> cadastros.cadastrar(autorCadastro, "tipo", cadastroGoogle("nao_permitido_" + UUID.randomUUID())))
                .isInstanceOf(PlacesException.class);
        assertThat(restaurantes.count()).isEqualTo(antes);
        UUID autor = conta().id();
        var meal = publicar(autor, "1");
        places.falhar = true;
        var fallback = cadastros.cadastrar(autorCadastro, "falha", cadastroGoogle("falha_" + UUID.randomUUID()));
        assertThat(fallback.situacao()).isEqualTo("CRIADO_SEM_GOOGLE");
        assertThat(fallback.restaurante().googlePlaceId()).isNull();
        assertThat(restauranteService.buscar("arroz", UUID.randomUUID()).estadoExterno()).isEqualTo("INDISPONIVEL");
        assertThat(restaurantes.count()).isEqualTo(antes + 1);
        var perfil = restauranteService.consultar(restaurante);
        assertThat(perfil.dadosExternosDisponiveis()).isFalse();
        assertThat(perfil.nome()).isNull();
        assertThat(perfil.notaMedia()).isEqualByComparingTo("1");
        assertThat(perfil.quantidadeAvaliacoes()).isEqualTo(1);
        assertThat(consultas.consultar(autor, meal.id())).isEqualTo(meal);
        assertThat(publicar(autor, "2")).isNotNull();
        assertThat(restauranteService.consultar(restaurante).notaMedia()).isEqualByComparingTo("1.5");
    }

    @Test
    void idempotenciaGuardaSoAReferenciaEMantemOHash() {
        // P1-5 (V19): sem coluna de resposta; a repetição é reconhecida só por chave + hash.
        assertThat(jdbc.queryForObject("""
                select count(*) from information_schema.columns
                where table_name = 'publicacoes_idempotentes' and column_name = 'resposta_json'""", Integer.class)).isZero();
        UUID autor = conta().id();
        var pedido = pedido(autor, "5");
        var original = meals.publicar(autor, "chave-estavel", pedido);
        String hash = jdbc.queryForObject("select hash_requisicao from publicacoes_idempotentes where autor_id = ?", String.class, autor);
        assertThat(meals.publicar(autor, "chave-estavel", pedido).id()).isEqualTo(original.id());
        assertThat(jdbc.queryForObject("select hash_requisicao from publicacoes_idempotentes where autor_id = ?", String.class, autor)).isEqualTo(hash);
        assertThat(jdbc.queryForObject("select resultado_id from publicacoes_idempotentes where autor_id = ?", UUID.class, autor))
                .isEqualTo(original.id());
        assertThat(totalMeals(autor)).isEqualTo(1);
    }

    @Test
    void legadoComDadosPropriosContinuaLegivelEPermitePublicacaoSemPlaces() {
        UUID autor = conta().id();
        var antiga = publicar(autor, "4");
        jdbc.update("update restaurantes set google_place_id = null, places_validado_em = null, origem = 'LEGADO', nome = 'Nome próprio legado', endereco = 'Endereço próprio' where id = ?", restaurante);
        int chamadas = places.chamadas.get();
        var perfil = restauranteService.consultar(restaurante);
        assertThat(perfil.origem()).isEqualTo("LEGADO");
        assertThat(perfil.nome()).isEqualTo("Nome próprio legado");
        assertThat(places.chamadas.get()).isEqualTo(chamadas);
        assertThat(consultas.consultar(autor, antiga.id()).restaurante().nome()).isEqualTo("Nome próprio legado");
        assertThat(meals.editar(autor, antiga.id(), editar(antiga, restaurante, "3")).notaOverall()).isEqualByComparingTo("3");
        assertThat(publicar(autor, "5").restaurante().id()).isEqualTo(restaurante);
        UUID legado = restaurante;
        restaurante = selecionar("novo_" + UUID.randomUUID()).id();
        var nova = publicar(autor, "5");
        assertThat(meals.editar(autor, nova.id(), editar(nova, legado, "2")).restaurante().id()).isEqualTo(legado);
    }

    @Test
    void contasPublicasPermitemLeituraSemSeguirERejeitamPrivacidade() throws Exception {
        var autor = conta();
        var leitor = conta();
        String token = auth.login(new LoginRequest(leitor.username(), SENHA)).token();
        var meal = publicar(autor.id(), "5");
        var perfil = http("GET", "/api/usuarios/" + autor.id(), token, null, null);
        assertThat(perfil.statusCode()).isEqualTo(200);
        assertThat(perfil.body()).doesNotContain("email", "celular", "senha", "sessao", "token");
        assertThat(http("GET", "/api/usuarios/" + autor.id() + "/meals", token, null, null).body()).contains(meal.id().toString());
        assertThat(http("GET", "/api/meals/" + meal.id(), token, null, null).statusCode()).isEqualTo(200);
        assertThat(consultas.feed(leitor.id(), AbaFeed.SEGUINDO, null, 20).itens()).isEmpty();
        for (String campo : List.of("isPrivate", "privateAccount", "visibilidade")) {
            var cadastro = (tools.jackson.databind.node.ObjectNode) json.valueToTree(new CadastroRequest("priv_teste", "priv@example.test", NOME_TESTE, SENHA));
            cadastro.put(campo, true);
            assertThat(http("POST", "/api/auth/cadastro", null, json.writeValueAsString(cadastro), null).statusCode()).isEqualTo(400);
            var atualizacao = (tools.jackson.databind.node.ObjectNode) json.valueToTree(new AtualizarContaRequest(leitor.username(), leitor.email(), leitor.nome(), leitor.bio()));
            atualizacao.put(campo, false);
            assertThat(http("PUT", "/api/usuarios/me", token, json.writeValueAsString(atualizacao), null).statusCode()).isEqualTo(400);
        }
        assertThat(http("PUT", "/api/usuarios/" + autor.id() + "/seguimento", token, null, null).statusCode()).isEqualTo(204);
        assertThat(consultas.feed(leitor.id(), AbaFeed.SEGUINDO, null, 20).itens()).hasSize(1);
    }

    @Test
    void contratoHttpPlacesPropagaSessaoERejeitaNomeLivre() throws Exception {
        var usuario = conta();
        String token = auth.login(new LoginRequest(usuario.username(), SENHA)).token();
        UUID sessaoPlaces = UUID.randomUUID();
        places.sugestoes = List.of(new SugestaoLugar("ChIJ_http", "Arroz da Casa, Rua Grande, Centro", "Arroz da Casa",
                "Rua Grande, Centro"));
        var sugestoes = http("GET", "/api/restaurantes?termo=arroz&tokenSessao=" + sessaoPlaces, token, null, null);
        places.sugestoes = PlacesSimulado.SUGESTOES_PADRAO;
        assertThat(sugestoes.statusCode()).isEqualTo(200);
        assertThat(sugestoes.headers().firstValue("Cache-Control")).hasValue("no-store");
        assertThat(places.ultimoToken).isEqualTo(sessaoPlaces);
        // E3: lista única; a linha do Google traz nome em cima e rua/bairro embaixo.
        var resultados = json.readTree(sugestoes.body()).path("resultados");
        var google = resultados.get(resultados.size() - 1);
        assertThat(google.path("tipo").asString()).isEqualTo("GOOGLE");
        assertThat(google.path("nome").asString()).isEqualTo("Arroz da Casa");
        assertThat(google.path("endereco").asString()).isEqualTo("Rua Grande, Centro");
        assertThat(google.path("googlePlaceId").asString()).isEqualTo("ChIJ_http");
        String placeId = "http_" + UUID.randomUUID();
        String corpo = json.writeValueAsString(new SelecionarRestauranteRequest(placeId, sessaoPlaces));
        assertThat(http("POST", "/api/restaurantes/selecoes", token, corpo.substring(0, corpo.length() - 1) + ",\"nome\":\"Nome forjado\"}", null).statusCode()).isEqualTo(400);
        assertThat(http("POST", "/api/restaurantes/selecoes", token, corpo, null).statusCode()).isEqualTo(422);
        selecionar(placeId); // Referência pré-catálogo de teste, não cria via endpoint aposentado.
        var selecionado = http("POST", "/api/restaurantes/selecoes", token, corpo, null);
        assertThat(selecionado.statusCode()).isEqualTo(200);
        String id = json.readTree(selecionado.body()).path("id").asString();
        int antesDoPerfil = places.chamadas.get();
        assertThat(http("GET", "/api/restaurantes/" + id, token, null, null).statusCode()).isEqualTo(200);
        // T01: o perfil não consulta o Google, nem para referência antiga sem nome próprio.
        assertThat(places.chamadas.get()).isEqualTo(antesDoPerfil);
        assertThat(places.ultimoToken).isEqualTo(sessaoPlaces);
        places.falhar = true;
        assertThat(http("POST", "/api/restaurantes/selecoes", token, corpo, null).statusCode()).isEqualTo(200);
        int chamadas = places.chamadas.get();
        assertThat(http("GET", "/api/restaurantes/" + id + "/meals", token, null, null).statusCode()).isEqualTo(200);
        assertThat(places.chamadas.get()).isEqualTo(chamadas);
    }

    @Test
    void fotoSoltaDoPostSoOAutorConsultaENaoUsadaSaiEm24Horas() throws Exception {
        // T16 (P-04): o app envia a foto ao tocar em Publicar; até entrar numa Meal ela é da pessoa e não é pública.
        var autor = conta();
        var outro = conta();
        String tokenAutor = auth.login(new LoginRequest(autor.username(), SENHA)).token();
        String tokenOutro = auth.login(new LoginRequest(outro.username(), SENHA)).token();
        byte[] jpeg = gerarJpegTeste(600, 800, Color.ORANGE);
        assertThat(httpMultipart("/api/fotos", null, jpeg).statusCode()).isEqualTo(401);
        var envio = httpMultipart("/api/fotos", tokenAutor, jpeg);
        assertThat(envio.statusCode()).isEqualTo(201);
        assertThat(envio.headers().firstValue("Cache-Control")).hasValue("no-store");
        UUID fotoId = UUID.fromString(json.readTree(envio.body()).path("id").asString());
        assertThat(jdbc.queryForObject("select meal_id is null from fotos_meal where id = ?", Boolean.class, fotoId)).isTrue();
        assertThat(http("GET", "/api/fotos/" + fotoId, tokenOutro, null, null).statusCode()).isEqualTo(403);
        assertThat(http("GET", "/api/fotos/" + fotoId, tokenAutor, null, null).statusCode()).isEqualTo(200);
        processarFilaAte(fotoId);
        assertThat(httpBytes("/api/fotos/" + fotoId + "/conteudo", tokenAutor).statusCode()).isEqualTo(404);
        String chave = jdbc.queryForObject("select chave_arquivo from fotos where id = ?", String.class, fotoId);
        clock.agora = clock.agora.plus(Duration.ofHours(23));
        fotoService.limparArquivosExpiradosEOrfaos();
        assertThat(jdbc.queryForObject("select status from fotos where id = ?", String.class, fotoId)).isNotEqualTo("REMOVIDA");
        assertThat(armazenamentoFotos.existe(chave)).isTrue();
        clock.agora = clock.agora.plus(Duration.ofHours(1));
        fotoService.limparArquivosExpiradosEOrfaos();
        assertThat(jdbc.queryForObject("select status from fotos where id = ?", String.class, fotoId)).isEqualTo("REMOVIDA");
        assertThat(armazenamentoFotos.existe(chave)).isFalse();
    }

    @Test
    void uploadFotoPerfilEDoPostPermanecePrivadoAteAprovacaoETrocaNaEdicaoRemoveAAnterior() throws Exception {
        var autor = conta();
        var leitor = conta();
        String tokenAutor = auth.login(new LoginRequest(autor.username(), SENHA)).token();
        String tokenLeitor = auth.login(new LoginRequest(leitor.username(), SENHA)).token();
        byte[] jpeg600x800 = gerarJpegTeste(600, 800, new Color(40, 140, 90));

        var uploadPerfil = httpMultipart("/api/usuarios/me/foto", tokenAutor, jpeg600x800);
        assertThat(uploadPerfil.statusCode()).isEqualTo(201);
        UUID fotoPerfilId = UUID.fromString(json.readTree(uploadPerfil.body()).path("id").asString());

        var uploadPost = httpMultipart("/api/fotos", tokenAutor, jpeg600x800);
        assertThat(uploadPost.statusCode()).isEqualTo(201);
        UUID fotoPostId = UUID.fromString(json.readTree(uploadPost.body()).path("id").asString());
        String hash1 = jdbc.queryForObject("select hash_conteudo from fotos where id = ?", String.class, fotoPostId);
        var meal = meals.publicar(autor.id(), UUID.randomUUID().toString(), new MealRequest(restaurante,
                List.of(new DishRequest(null, "Prato", new BigDecimal("4.5"), fotoPostId)), null, null, null, null));
        assertThat(http("DELETE", "/api/fotos/" + fotoPostId, tokenLeitor, null, null).statusCode()).isEqualTo(403);

        // Enquanto PENDENTE, conteúdo e miniatura retornam 404 e perfis/Meals não expõem foto.
        assertThat(fotosDoCard(meal)).isEmpty();
        assertThat(httpBytes("/api/fotos/" + fotoPerfilId + "/conteudo", tokenAutor).statusCode()).isEqualTo(404);
        assertThat(httpBytes("/api/fotos/" + fotoPostId + "/conteudo", tokenLeitor).statusCode()).isEqualTo(404);
        assertThat(httpBytes("/api/fotos/" + fotoPostId + "/miniatura", tokenLeitor).statusCode()).isEqualTo(404);
        assertThat(usuarios.consultar(autor.id()).foto()).isNull();
        assertThat(fotosDoCard(consultas.consultar(autor.id(), meal.id()))).isEmpty();
        assertThat(http("GET", "/api/fotos/" + fotoPostId, tokenLeitor, null, null).statusCode()).isEqualTo(403);
        assertThat(http("GET", "/api/fotos/" + fotoPostId, tokenAutor, null, null).statusCode()).isEqualTo(200);

        // Executa a fila automática de moderação -> ambas aprovadas.
        processarFilaAte(fotoPerfilId, fotoPostId);
        assertThat(usuarios.consultar(autor.id()).foto()).isNotNull();
        assertThat(usuarios.consultar(autor.id()).foto().id()).isEqualTo(fotoPerfilId);
        assertThat(fotosDoCard(consultas.consultar(autor.id(), meal.id()))).singleElement().satisfies(f -> {
            assertThat(f.id()).isEqualTo(fotoPostId);
            assertThat(f.url()).isEqualTo("/api/fotos/" + fotoPostId + "/conteudo");
            assertThat(f.urlMiniatura()).isEqualTo("/api/fotos/" + fotoPostId + "/miniatura");
        });

        var leituraConteudo = httpBytes("/api/fotos/" + fotoPostId + "/conteudo", tokenLeitor);
        assertThat(leituraConteudo.statusCode()).isEqualTo(200);
        assertThat(leituraConteudo.headers().firstValue("Content-Type")).hasValue("image/jpeg");
        assertThat(cacheControl(leituraConteudo)).containsExactlyInAnyOrder("public", "max-age=21600");
        assertThat(leituraConteudo.body().length).isGreaterThan(100);
        assertThat(httpBytes("/api/fotos/" + fotoPostId + "/miniatura", tokenLeitor).statusCode()).isEqualTo(200);
        assertThat(httpBytes("/api/fotos/" + fotoPostId + "/conteudo", null).statusCode()).isEqualTo(200);

        // Trocar a foto na edição: a nova nasce PENDENTE e a anterior é removida, com os arquivos.
        String chaveAntiga = jdbc.queryForObject("select chave_arquivo from fotos where id = ?", String.class, fotoPostId);
        UUID novaFotoId = UUID.fromString(json.readTree(httpMultipart("/api/fotos", tokenAutor,
                gerarJpegTeste(750, 1000, new Color(200, 60, 40))).body()).path("id").asString());
        assertThat(jdbc.queryForObject("select hash_conteudo from fotos where id = ?", String.class, novaFotoId)).isNotEqualTo(hash1);
        var editada = meals.editar(autor.id(), meal.id(), new MealRequest(restaurante,
                List.of(new DishRequest(meal.dishes().getFirst().id(), "Prato", new BigDecimal("4.5"), novaFotoId)),
                null, null, null, meal.versao()));
        assertThat(fotosDoCard(editada)).isEmpty();
        assertThat(httpBytes("/api/fotos/" + fotoPostId + "/conteudo", tokenLeitor).statusCode()).isEqualTo(404);
        assertThat(armazenamentoFotos.existe(chaveAntiga)).isFalse();
        assertThat(jdbc.queryForObject("select status from fotos where id = ?", String.class, fotoPostId)).isEqualTo("REMOVIDA");
        assertThat(fotosDa(meal.id())).containsExactly(novaFotoId);
    }

    @Test
    void publicarExigeUmaFotoSoltaDaPropriaPessoaEmCadaPratoNaOrdemDosPratos() throws Exception {
        // V21 (decisão 1, 01/12): cada prato leva a sua foto; a 1ª é a capa. Foto de outra conta, já usada, vencida,
        // rejeitada ou inexistente: a mesma recusa, sem revelar se a foto existe.
        UUID autor = conta().id();
        UUID outro = conta().id();
        java.util.function.Function<List<UUID>, MealRequest> com = fotos -> new MealRequest(restaurante,
                fotos.stream().map(f -> new DishRequest(null, "Prato", new BigDecimal("4"), f)).toList(), null, null, null, null);
        var semFoto = new MealRequest(restaurante, List.of(new DishRequest(null, "Prato", new BigDecimal("4"), null)), null, null, null, null);
        assertThatThrownBy(() -> meals.publicar(autor, "sem-foto", semFoto)).isInstanceOf(RegraNegocioException.class);
        UUID repetida = foto(autor);
        assertThat(mensagem(() -> meals.publicar(autor, "repetida", com.apply(List.of(repetida, repetida)))))
                .isEqualTo("Use uma foto diferente em cada prato.");
        String recusa = mensagem(() -> meals.publicar(autor, "de-outro", com.apply(List.of(foto(outro)))));
        assertThat(mensagem(() -> meals.publicar(autor, "inexistente", com.apply(List.of(UUID.randomUUID()))))).isEqualTo(recusa);
        UUID rejeitada = foto(autor);
        jdbc.update("update fotos set status = 'REJEITADA' where id = ?", rejeitada);
        assertThat(mensagem(() -> meals.publicar(autor, "rejeitada", com.apply(List.of(rejeitada))))).isEqualTo(recusa);
        UUID vencida = foto(autor);
        clock.agora = clock.agora.plus(Duration.ofHours(24));
        assertThat(mensagem(() -> meals.publicar(autor, "vencida", com.apply(List.of(vencida))))).isEqualTo(recusa);
        assertThat(totalMeals(autor)).isZero();

        clock.agora = AGORA.plus(Duration.ofHours(25));
        List<UUID> dez = new ArrayList<>();
        for (int i = 0; i < 10; i++) dez.add(foto(autor));
        var meal = meals.publicar(autor, "dez", com.apply(dez));
        assertThat(fotosDa(meal.id())).containsExactlyElementsOf(dez);
        assertThat(meal.dishes().stream().map(d -> fotoDoPrato(d.id())).toList()).containsExactlyElementsOf(dez);
        assertThat(mensagem(() -> meals.publicar(autor, "ja-usada", com.apply(List.of(dez.getFirst()))))).isEqualTo(recusa);
        jdbc.update("update fotos set status = 'APROVADA' where id in (select id from fotos_meal where meal_id = ?)", meal.id());
        assertThat(fotosDoCard(consultas.consultar(autor, meal.id()))).extracting(FotoPublicaResponse::id).containsExactlyElementsOf(dez);
        // Duas publicações simultâneas com a mesma foto: só uma leva a foto.
        UUID disputada = foto(autor);
        var resultados = paralelo(2, i -> {
            try { return meals.publicar(autor, "disputa-" + i, com.apply(List.of(disputada))).id().toString(); }
            catch (RegraNegocioException ex) { return "recusada"; }
        });
        assertThat(resultados).containsOnlyOnce("recusada");
        // Pelo HTTP, a recusa é 400 dados_invalidos.
        String token = auth.login(new LoginRequest(jdbc.queryForObject("select username from usuarios where id = ?", String.class, autor), SENHA)).token();
        var resposta = http("POST", "/api/meals", token, json.writeValueAsString(com.apply(List.of(foto(outro)))), "http-de-outro");
        assertThat(resposta.statusCode()).isEqualTo(400);
        assertThat(json.readTree(resposta.body()).path("codigo").asString()).isEqualTo("dados_invalidos");
    }

    @Test
    void edicaoTrocaFotoDePratoTrocaFotosEntrePratosERemoveAQueSaiEExclusaoEncerraTodas() throws Exception {
        UUID autor = conta().id();
        // f2 mantém a tarefa de moderação ativa, para conferir que ela é cancelada quando a foto sai.
        UUID f1 = foto(autor), f2 = fotoService.enviarSoltaBytes(autor, JPEG_TESTE).id(), f3 = foto(autor);
        var meal = meals.publicar(autor, UUID.randomUUID().toString(), new MealRequest(restaurante, List.of(
                new DishRequest(null, "Um", new BigDecimal("5"), f1), new DishRequest(null, "Dois", new BigDecimal("4"), f2)),
                null, null, null, null));
        UUID d1 = meal.dishes().get(0).id(), d2 = meal.dishes().get(1).id();
        var outraMeal = publicar(autor, "4");
        String chave2 = jdbc.queryForObject("select chave_arquivo from fotos where id = ?", String.class, f2);
        java.util.function.BiFunction<List<UUID>, Long, MealRequest> com = (fotos, versao) -> new MealRequest(restaurante, List.of(
                new DishRequest(d1, "Um", new BigDecimal("5"), fotos.get(0)), new DishRequest(d2, "Dois", new BigDecimal("4"), fotos.get(1))),
                null, null, null, versao);
        // Foto de outro post: recusa, sem mexer nas fotos.
        assertThatThrownBy(() -> meals.editar(autor, meal.id(), com.apply(List.of(f1, fotosDa(outraMeal.id()).getFirst()), meal.versao())))
                .isInstanceOf(RegraNegocioException.class);
        // Foto inexistente na edição: a mesma recusa de "foto de outra conta", sem erro de banco (não revela se existe).
        String recusa = mensagem(() -> meals.editar(autor, meal.id(), com.apply(List.of(f1, foto(conta().id())), meal.versao())));
        assertThat(mensagem(() -> meals.editar(autor, meal.id(), com.apply(List.of(f1, UUID.randomUUID()), meal.versao()))))
                .isEqualTo(recusa);
        assertThat(fotosDa(meal.id())).containsExactly(f1, f2);
        // O 1º prato ganha f3 (nova capa), o 2º passa a usar f1 e f2 sai: removida, com a tarefa cancelada e os arquivos apagados.
        var editada = meals.editar(autor, meal.id(), com.apply(List.of(f3, f1), meal.versao()));
        assertThat(fotosDa(meal.id())).containsExactly(f3, f1);
        assertThat(List.of(fotoDoPrato(d1), fotoDoPrato(d2))).containsExactly(f3, f1);
        assertThat(jdbc.queryForObject("select status from fotos where id = ?", String.class, f2)).isEqualTo("REMOVIDA");
        assertThat(jdbc.queryForObject("select estado from tarefas_moderacao where foto_id = ?", String.class, f2)).isEqualTo("CANCELADA");
        assertThat(armazenamentoFotos.existe(chave2)).isFalse();
        // Os dois pratos trocam de foto entre si (as unicidades só são conferidas no fim da transação).
        meals.editar(autor, meal.id(), com.apply(List.of(f1, f3), editada.versao()));
        assertThat(fotosDa(meal.id())).containsExactly(f1, f3);
        assertThat(List.of(fotoDoPrato(d1), fotoDoPrato(d2))).containsExactly(f1, f3);
        // Excluir o post remove todas as fotos dele e limpa os arquivos.
        String chave1 = jdbc.queryForObject("select chave_arquivo from fotos where id = ?", String.class, f1);
        meals.excluir(autor, meal.id());
        assertThat(jdbc.queryForList("select status from fotos where id in (?, ?)", String.class, f1, f3)).containsOnly("REMOVIDA");
        assertThat(armazenamentoFotos.existe(chave1)).isFalse();
    }

    @Test
    void moderacaoAutomaticaRejeitaTrataFalhaTecnicaComBackoffExaustaoELimpezaRetencao() throws Exception {
        var autor = conta();
        String token = auth.login(new LoginRequest(autor.username(), SENHA)).token();
        byte[] jpeg = gerarJpegTeste(600, 800, Color.MAGENTA);

        // 1) Foto rejeitada automaticamente por sinal crítico >= 80%.
        moderacaoSimulada.sinais = Map.of("explicit_nudity", "91.20");
        UUID fotoRejeitada = UUID.fromString(json.readTree(httpMultipart("/api/usuarios/me/foto", token, jpeg).body()).path("id").asString());
        String chaveRejeitada = jdbc.queryForObject("select chave_arquivo from fotos where id = ?", String.class, fotoRejeitada);
        processadorModeracao.processarLote();
        assertThat(jdbc.queryForObject("select status from fotos where id = ?", String.class, fotoRejeitada)).isEqualTo("REJEITADA");
        assertThat(httpBytes("/api/fotos/" + fotoRejeitada + "/conteudo", token).statusCode()).isEqualTo(404);
        assertThat(jdbc.queryForObject("select resultado from registros_moderacao where foto_id = ?", String.class, fotoRejeitada)).isEqualTo("REJEITAR");

        // 2) Falha técnica nunca aprova foto: reagenda com backoff e após 3 falhas encaminha para EM_REVISAO.
        moderacaoSimulada.falhar = true;
        UUID fotoComFalha = UUID.fromString(json.readTree(httpMultipart("/api/fotos", token, jpeg).body()).path("id").asString());

        processadorModeracao.processarLote();
        assertThat(jdbc.queryForObject("select status from fotos where id = ?", String.class, fotoComFalha)).isEqualTo("PENDENTE");
        assertThat(jdbc.queryForObject("select tentativas from tarefas_moderacao where foto_id = ?", Integer.class, fotoComFalha)).isEqualTo(1);

        clock.agora = clock.agora.plusSeconds(5);
        processadorModeracao.processarLote();
        assertThat(jdbc.queryForObject("select status from fotos where id = ?", String.class, fotoComFalha)).isEqualTo("PENDENTE");
        assertThat(jdbc.queryForObject("select tentativas from tarefas_moderacao where foto_id = ?", Integer.class, fotoComFalha)).isEqualTo(2);

        clock.agora = clock.agora.plusSeconds(15);
        processadorModeracao.processarLote();
        assertThat(jdbc.queryForObject("select status from fotos where id = ?", String.class, fotoComFalha)).isEqualTo("EM_REVISAO");
        assertThat(jdbc.queryForObject("select estado from tarefas_moderacao where foto_id = ?", String.class, fotoComFalha)).isEqualTo("CONCLUIDA");
        assertThat(jdbc.queryForObject("select count(*) from registros_moderacao where foto_id = ? and resultado = 'FALHA_TECNICA'", Integer.class, fotoComFalha)).isEqualTo(3);

        // 3) Retenção de rejeitadas: após 7 dias sem contestação, apaga arquivos do storage.
        assertThat(armazenamentoFotos.existe(chaveRejeitada)).isTrue();
        clock.agora = clock.agora.plus(Duration.ofDays(8));
        fotoService.limparArquivosExpiradosEOrfaos();
        assertThat(armazenamentoFotos.existe(chaveRejeitada)).isFalse();
        assertThat(jdbc.queryForObject("select arquivos_limpos_em is not null from fotos where id = ?", Boolean.class, fotoRejeitada)).isTrue();
    }

    @Test
    void recuperaReservaExpiradaEIgnoraConclusaoDeWorkerAtrasado() {
        var autor = conta();
        byte[] jpeg = gerarJpegTeste(600, 800, Color.GRAY);
        var enviada = fotoService.enviarPerfilBytes(autor.id(), jpeg);
        UUID tarefaId = jdbc.queryForObject("select id from tarefas_moderacao where foto_id = ?", UUID.class, enviada.id());

        var reservaAntiga = moderacaoTransacional.reservar(tarefaId).orElseThrow();
        assertThat(jdbc.queryForObject("select estado from tarefas_moderacao where id = ?", String.class, tarefaId)).isEqualTo("EM_EXECUCAO");

        // Simula queda do worker além da janela de reserva (30s em teste): nova reserva assume a tarefa.
        clock.agora = clock.agora.plusSeconds(40);
        var reservaNova = moderacaoTransacional.reservar(tarefaId).orElseThrow();
        assertThat(reservaNova.tokenReserva()).isNotEqualTo(reservaAntiga.tokenReserva());
        assertThat(moderacaoTransacional.concluirAutomatica(
                tarefaId, reservaNova.tokenReserva(), reservaNova.hashConteudo(),
                new ResultadoProvedor("simulado", "1.0", Map.of()),
                new PoliticaModeracao.DecisaoPolitica(ResultadoModeracao.APROVAR, "Aprovada pelo worker ativo."))).isTrue();
        assertThat(jdbc.queryForObject("select status from fotos where id = ?", String.class, enviada.id())).isEqualTo("APROVADA");

        // Worker antigo atrasado tenta rejeitar usando o token antigo -> ignorado!
        assertThat(moderacaoTransacional.concluirAutomatica(
                tarefaId, reservaAntiga.tokenReserva(), reservaAntiga.hashConteudo(),
                new ResultadoProvedor("simulado", "1.0", Map.of("explicit_nudity", "99.00")),
                new PoliticaModeracao.DecisaoPolitica(ResultadoModeracao.REJEITAR, "Resultado atrasado."))).isFalse();
        assertThat(jdbc.queryForObject("select status from fotos where id = ?", String.class, enviada.id())).isEqualTo("APROVADA");
    }

    @Test
    void contestacaoDoAutorERevisaoHumanaPorModeradorComAuditoria() throws Exception {
        var autor = conta();
        String tokenAutor = auth.login(new LoginRequest(autor.username(), SENHA)).token();
        byte[] jpeg = gerarJpegTeste(600, 800, Color.YELLOW);

        moderacaoSimulada.sinais = Map.of("explicit_nudity", "85.00");
        UUID fotoId = UUID.fromString(json.readTree(httpMultipart("/api/usuarios/me/foto", tokenAutor, jpeg).body()).path("id").asString());
        processarFilaAte(fotoId);
        assertThat(jdbc.queryForObject("select status from fotos where id = ?", String.class, fotoId)).isEqualTo("REJEITADA");

        // Autor contesta a rejeição automática -> passa para EM_REVISAO.
        var contestacao = http("POST", "/api/fotos/" + fotoId + "/contestacao", tokenAutor,
                json.writeValueAsString(new ContestacaoFotoRequest("É um prato regional legítimo.")), null);
        assertThat(contestacao.statusCode()).isEqualTo(200);
        assertThat(json.readTree(contestacao.body()).path("status").asString()).isEqualTo("EM_REVISAO");

        // Usuário comum não tem acesso aos endpoints administrativos.
        assertThat(http("GET", "/api/moderacao/fotos", tokenAutor, null, null).statusCode()).isEqualTo(403);
        assertThat(http("POST", "/api/moderacao/fotos/" + fotoId + "/revisao", tokenAutor,
                json.writeValueAsString(new RevisaoFotoRequest(ResultadoModeracao.APROVAR, "Tentativa indevida")), null).statusCode()).isEqualTo(403);

        // Moderador configurado em jambu.fotos.moderadores (pelo UUID) analisa e aprova.
        var admin = garantirModerador();
        String tokenAdmin = auth.login(new LoginRequest(admin.username(), SENHA)).token();
        var fila = http("GET", "/api/moderacao/fotos?status=EM_REVISAO", tokenAdmin, null, null);
        assertThat(fila.statusCode()).isEqualTo(200);
        assertThat(fila.body()).contains(fotoId.toString());

        // Moderador pode inspecionar o binário mesmo antes da aprovação pública.
        assertThat(httpBytes("/api/moderacao/fotos/" + fotoId + "/conteudo", tokenAdmin).statusCode()).isEqualTo(200);

        var decisao = http("POST", "/api/moderacao/fotos/" + fotoId + "/revisao", tokenAdmin,
                json.writeValueAsString(new RevisaoFotoRequest(ResultadoModeracao.APROVAR, "Verificado manualmente pela moderação.")), null);
        assertThat(decisao.statusCode()).isEqualTo(200);
        assertThat(json.readTree(decisao.body()).path("status").asString()).isEqualTo("APROVADA");
        assertThat(usuarios.consultar(autor.id()).foto()).isNotNull();
        assertThat(jdbc.queryForObject(
                "select count(*) from registros_moderacao where foto_id = ? and origem = 'HUMANA' and resultado = 'APROVAR' and revisor_id = ?",
                Integer.class, fotoId, admin.id())).isEqualTo(1);
    }

    @Test
    void founderReprovaFotoDoPostEOPostInteiroSaiParaTodos() throws Exception {
        // T18 (RN-18, F5, decisão de 25/10): reprovar (REJEITAR ou remoção administrativa) exclui o post inteiro;
        // todas as fotos dele ficam REMOVIDA, com os arquivos apagados. A reprovação fica no histórico.
        var autor = conta();
        var leitor = conta();
        String tokenLeitor = auth.login(new LoginRequest(leitor.username(), SENHA)).token();
        String tokenAdmin = auth.login(new LoginRequest(garantirModerador().username(), SENHA)).token();
        UUID impropria = foto(autor.id()), outra = foto(autor.id());
        var meal = meals.publicar(autor.id(), UUID.randomUUID().toString(), new MealRequest(restaurante,
                List.of(new DishRequest(null, "Prato", new BigDecimal("4"), outra), new DishRequest(null, "Outro", new BigDecimal("4"), impropria)),
                null, null, null, null));
        String chaveOutra = jdbc.queryForObject("select chave_arquivo from fotos where id = ?", String.class, outra);
        var revisao = http("POST", "/api/moderacao/fotos/" + impropria + "/revisao", tokenAdmin,
                json.writeValueAsString(new RevisaoFotoRequest(ResultadoModeracao.REJEITAR, "Conteúdo impróprio.")), null);
        assertThat(revisao.statusCode()).isEqualTo(200);
        assertThat(json.readTree(revisao.body()).path("status").asString()).isEqualTo("REMOVIDA");
        assertThat(http("GET", "/api/meals/" + meal.id(), tokenLeitor, null, null).statusCode()).isEqualTo(404);
        assertThat(feedCompleto(tokenLeitor, "PARA_VOCE")).doesNotContain(meal.id());
        assertThat(jdbc.queryForList("select status from fotos where id in (?, ?)", String.class, impropria, outra)).containsOnly("REMOVIDA");
        assertThat(armazenamentoFotos.existe(chaveOutra)).isFalse();
        assertThat(jdbc.queryForObject("select count(*) from registros_moderacao where foto_id = ? and origem = 'HUMANA' and resultado = 'REJEITAR'",
                Integer.class, impropria)).isEqualTo(1);
        // A remoção administrativa da foto de um post também tira o post.
        var segunda = publicar(autor.id(), "3");
        UUID fotoSegunda = fotosDa(segunda.id()).getFirst();
        assertThat(http("DELETE", "/api/moderacao/fotos/" + fotoSegunda, tokenAdmin, null, null).statusCode()).isEqualTo(204);
        assertThat(http("GET", "/api/meals/" + segunda.id(), tokenLeitor, null, null).statusCode()).isEqualTo(404);
        // A reprovação automática só esconde a foto: o post continua.
        var terceira = publicar(autor.id(), "5");
        UUID fotoTerceira = fotosDa(terceira.id()).getFirst();
        jdbc.update("update tarefas_moderacao set estado = 'AGUARDANDO' where foto_id = ?", fotoTerceira);
        moderacaoSimulada.sinais = Map.of("explicit_nudity", "95.00");
        moderacaoService.processar(jdbc.queryForObject("select id from tarefas_moderacao where foto_id = ?", UUID.class, fotoTerceira));
        assertThat(jdbc.queryForObject("select status from fotos where id = ?", String.class, fotoTerceira)).isEqualTo("REJEITADA");
        assertThat(http("GET", "/api/meals/" + terceira.id(), tokenLeitor, null, null).statusCode()).isEqualTo(200);
    }

    @Test
    void nomeDeUsuarioNaoConcedeNemTiraPermissaoDeModeradorDeFoto() throws Exception {
        // O moderador é o UUID configurado em jambu.fotos.moderadores, como os revisores de restaurantes: quem se
        // cadastra ou troca para o nome de um moderador não modera, e o moderador que troca de nome continua.
        var moderador = garantirModerador();
        String tokenModerador = auth.login(new LoginRequest(moderador.username(), SENHA)).token();
        var impostor = conta();
        String tokenImpostor = auth.login(new LoginRequest(impostor.username(), SENHA)).token();
        String novoNome = "mod_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        assertThat(http("PUT", "/api/usuarios/me", tokenModerador,
                json.writeValueAsString(new AtualizarContaRequest(novoNome, moderador.email(), moderador.nome(), moderador.bio())), null).statusCode()).isEqualTo(200);
        assertThat(http("PUT", "/api/usuarios/me", tokenImpostor,
                json.writeValueAsString(new AtualizarContaRequest(moderador.username(), impostor.email(), impostor.nome(), impostor.bio())), null).statusCode()).isEqualTo(200);
        assertThat(http("GET", "/api/moderacao/fotos", tokenImpostor, null, null).statusCode()).isEqualTo(403);
        assertThat(http("GET", "/api/moderacao/fotos", tokenModerador, null, null).statusCode()).isEqualTo(200);
        UUID fotoDoImpostor = foto(impostor.id());
        assertThat(http("GET", "/api/fotos/" + fotoDoImpostor, tokenModerador, null, null).statusCode()).isEqualTo(200);
    }

    /** Conta do moderador com o UUID fixo de jambu.fotos.moderadores (application-test.properties); nome aleatório. */
    private ContaResponse garantirModerador() {
        var existente = jdbc.query("select id, username, email, nome, bio from usuarios where id = ?",
                (rs, rowNum) -> new ContaResponse(UUID.fromString(rs.getString("id")), rs.getString("username"),
                        rs.getString("email"), rs.getString("nome"), rs.getString("bio")), MODERADOR);
        if (!existente.isEmpty()) return existente.getFirst();
        var conta = conta();
        jdbc.update("update usuarios set id = ? where id = ?", MODERADOR, conta.id());
        return new ContaResponse(MODERADOR, conta.username(), conta.email(), conta.nome(), conta.bio());
    }

    private static byte[] gerarJpegTeste(int largura, int altura, Color cor) {
        try {
            BufferedImage img = new BufferedImage(largura, altura, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            try {
                g.setColor(cor);
                g.fillRect(0, 0, largura, altura);
            } finally {
                g.dispose();
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(img, "jpeg", out);
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private HttpResponse<String> httpMultipart(String caminho, String token, byte[] arquivo) throws Exception {
        String boundary = "----JambuTesteBoundary" + UUID.randomUUID().toString().replace("-", "");
        ByteArrayOutputStream corpo = new ByteArrayOutputStream();
        corpo.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        corpo.write("Content-Disposition: form-data; name=\"arquivo\"; filename=\"foto.jpg\"\r\n".getBytes(StandardCharsets.UTF_8));
        corpo.write("Content-Type: image/jpeg\r\n\r\n".getBytes(StandardCharsets.UTF_8));
        corpo.write(arquivo);
        corpo.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + porta + caminho))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary);
        if (token != null) request.header("Authorization", "Bearer " + token);
        request.POST(HttpRequest.BodyPublishers.ofByteArray(corpo.toByteArray()));
        try (var client = HttpClient.newHttpClient()) {
            return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
    }

    private HttpResponse<byte[]> httpBytes(String caminho, String token) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + porta + caminho))
                .timeout(Duration.ofSeconds(15))
                .GET();
        if (token != null) request.header("Authorization", "Bearer " + token);
        try (var client = HttpClient.newHttpClient()) {
            return client.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
        }
    }

    private tools.jackson.databind.JsonNode itemDoFeed(String token, UUID mealId) throws Exception {
        String cursor = null;
        do {
            var corpo = json.readTree(http("GET", "/api/feed?aba=PARA_VOCE&limite=50" + (cursor == null ? "" : "&cursor=" + cursor), token, null, null).body());
            for (var item : corpo.path("itens")) if (item.path("id").asString().equals(mealId.toString())) return item;
            cursor = corpo.path("proximoCursor").isNull() ? null : corpo.path("proximoCursor").asString();
        } while (cursor != null);
        throw new AssertionError("Meal fora do feed: " + mealId);
    }
    private tools.jackson.databind.JsonNode card(String token, UUID mealId) throws Exception {
        var resposta = http("GET", "/api/meals/" + mealId, token, null, null);
        assertThat(resposta.statusCode()).isEqualTo(200);
        return json.readTree(resposta.body());
    }
    private tools.jackson.databind.JsonNode listaDeMeals(String caminho, String token) {
        try {
            var resposta = http("GET", caminho, token, null, null);
            assertThat(resposta.statusCode()).isEqualTo(200);
            return json.readTree(resposta.body()).path("itens");
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
    /** Quantas consultas o Hibernate preparou durante a chamada (estatísticas ligadas só aqui). */
    private long consultasPreparadas(Runnable chamada) {
        var estatisticas = entityManagerFactory.unwrap(org.hibernate.SessionFactory.class).getStatistics();
        estatisticas.setStatisticsEnabled(true);
        try {
            estatisticas.clear();
            chamada.run();
            return estatisticas.getPrepareStatementCount();
        } finally {
            estatisticas.setStatisticsEnabled(false);
        }
    }
    /**
     * Roda a fila de moderação até estas fotos saírem de PENDENTE. O lote é global, limitado e começa pelas tarefas
     * mais antigas: um único lote pode não chegar nelas quando outros testes deixaram fotos pendentes na frente.
     */
    private void processarFilaAte(UUID... fotos) {
        for (int volta = 0; volta < 50; volta++) {
            processadorModeracao.processarLote();
            Integer pendentes = jdbc.queryForObject("select count(*) from fotos where id = any(?) and status = 'PENDENTE'",
                    Integer.class, (Object) fotos);
            if (pendentes != null && pendentes == 0) return;
        }
        throw new AssertionError("Fotos ainda pendentes na fila de moderação: " + Arrays.toString(fotos));
    }
    /** Fotos do post enviadas e já aprovadas pela fila de moderação (fluxo real, sem tocar no banco). */
    private List<UUID> fotosAprovadas(UUID autor, int quantidade) {
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < quantidade; i++) ids.add(fotoService.enviarSoltaBytes(autor, JPEG_TESTE).id());
        processarFilaAte(ids.toArray(UUID[]::new));
        return ids;
    }
    /** Corpo JSON de POST/PUT /api/meals no formato da 2b: a foto vai dentro de cada prato. */
    private Map<String, Object> pedidoPorPrato(Long versao, List<Map<String, Object>> pratos) {
        var corpo = new LinkedHashMap<String, Object>();
        corpo.put("restauranteId", restaurante);
        corpo.put("dishes", pratos);
        if (versao != null) corpo.put("versao", versao);
        return corpo;
    }
    private static Map<String, Object> prato(UUID id, String nome, String nota, UUID fotoId) {
        var prato = new LinkedHashMap<String, Object>();
        if (id != null) prato.put("id", id);
        prato.put("nome", nome);
        prato.put("nota", new BigDecimal(nota));
        if (fotoId != null) prato.put("fotoId", fotoId);
        return prato;
    }
    /** Diretivas do Cache-Control, sem depender da ordem nem dos espaços. */
    private static List<String> cacheControl(HttpResponse<?> resposta) {
        return Arrays.stream(resposta.headers().firstValue("Cache-Control").orElse("").split(",")).map(String::trim)
                .filter(d -> !d.isEmpty()).toList();
    }
    /** Ids dos meus salvos (meals ou restaurantes), primeira página. */
    private List<String> salvos(String token, String tipo) throws Exception {
        var resposta = http("GET", "/api/eu/salvos/" + tipo + "?limite=50", token, null, null);
        assertThat(resposta.statusCode()).isEqualTo(200);
        List<String> ids = new ArrayList<>();
        json.readTree(resposta.body()).path("itens").forEach(item -> ids.add(item.path("id").asString()));
        return ids;
    }
    /** Valores de um campo em cada item de um array JSON. */
    /** Restaurante do catálogo com pin, para os testes do Explorar (raio de 20 km). */
    private UUID restauranteEm(double latitude, double longitude) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into restaurantes(id, google_place_id, places_validado_em, origem, latitude, longitude)
                values (?, ?, ?, 'GOOGLE_PLACES', ?, ?)""", id, "teste_" + id, java.sql.Timestamp.from(clock.instant()),
                latitude, longitude);
        return id;
    }
    private MealResponse publicarPrato(UUID autor, String nomePrato) {
        return meals.publicar(autor, UUID.randomUUID().toString(), new MealRequest(restaurante,
                List.of(new DishRequest(null, nomePrato, new BigDecimal("4"), foto(autor))), null, null, null, null));
    }
    private UUID restauranteComNome(String nome, String nomeNormalizado, String situacao) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into restaurantes(id, google_place_id, places_validado_em, origem, situacao, nome, nome_normalizado)
                values (?, ?, ?, 'GOOGLE_PLACES', ?, ?, ?)""", id, "teste_" + id, java.sql.Timestamp.from(clock.instant()),
                situacao, nome, nomeNormalizado);
        return id;
    }
    private static List<String> texto(JsonNode itens, String campo) {
        List<String> valores = new ArrayList<>();
        itens.forEach(item -> valores.add(item.path(campo).asString()));
        return valores;
    }
    /** Item de uma lista paginada (perfil, restaurante) pelo id da Meal, na primeira página. */
    private tools.jackson.databind.JsonNode itemDaLista(String caminho, String token, UUID mealId) throws Exception {
        var resposta = http("GET", caminho + "?limite=50", token, null, null);
        assertThat(resposta.statusCode()).isEqualTo(200);
        for (var item : json.readTree(resposta.body()).path("itens")) if (item.path("id").asString().equals(mealId.toString())) return item;
        throw new AssertionError("Meal fora da lista " + caminho + ": " + mealId);
    }
    /** Percorre todas as páginas do feed pelo cursor e devolve os IDs das Meals, na ordem. */
    private List<UUID> feedCompleto(String token, String aba) throws Exception {
        List<UUID> ids = new ArrayList<>();
        String cursor = null;
        do {
            var resposta = http("GET", "/api/feed?aba=" + aba + "&limite=50" + (cursor == null ? "" : "&cursor=" + cursor), token, null, null);
            assertThat(resposta.statusCode()).isEqualTo(200);
            var corpo = json.readTree(resposta.body());
            for (var item : corpo.path("itens")) ids.add(UUID.fromString(item.path("id").asString()));
            cursor = corpo.path("proximoCursor").isNull() ? null : corpo.path("proximoCursor").asString();
        } while (cursor != null);
        return ids;
    }
    private ContaResponse conta() {
        String nome = "teste_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        return auth.cadastrar(new CadastroRequest(nome, nome + "@example.test", NOME_TESTE, SENHA));
    }
    private MealRequest pedido(UUID autor, String... notas) {
        // Foto por prato (V21): cada prato leva a sua foto.
        return new MealRequest(restaurante, Arrays.stream(notas).map(n -> new DishRequest(null, "Prato fictício", new BigDecimal(n), foto(autor))).toList(),
                null, null, null, null);
    }
    private MealResponse publicar(UUID autor, String... notas) { return meals.publicar(autor, UUID.randomUUID().toString(), pedido(autor, notas)); }
    /** Mantém a foto do 1º prato (V21: a edição manda o fotoId de cada prato). */
    private MealRequest editar(MealResponse meal, UUID restauranteId, String nota) {
        return new MealRequest(restauranteId, List.of(new DishRequest(meal.dishes().getFirst().id(), "Prato editado", new BigDecimal(nota),
                fotoDoPrato(meal.dishes().getFirst().id()))), null, Modalidade.DELIVERY, null, meal.versao());
    }
    /** Foto solta da pessoa (T16), pelo mesmo caminho do POST /api/fotos. */
    private UUID foto(UUID autor) {
        UUID id = fotoService.enviarSoltaBytes(autor, JPEG_TESTE).id();
        // Foto de apoio sai da fila de moderação: o lote é de 10 e não pode atrasar as tarefas dos testes de foto.
        jdbc.update("update tarefas_moderacao set estado = 'CANCELADA' where foto_id = ?", id);
        return id;
    }
    private String mensagem(org.assertj.core.api.ThrowableAssert.ThrowingCallable chamada) {
        var erro = catchThrowable(chamada);
        assertThat(erro).isInstanceOf(RegraNegocioException.class);
        return erro.getMessage();
    }
    private UUID fotoDoPrato(UUID dishId) {
        return jdbc.queryForObject("select foto_id from dishes where id = ?", UUID.class, dishId);
    }
    /** Fotos aprovadas do card, na ordem dos pratos (equivale ao antigo "fotos" do post). */
    private static List<FotoPublicaResponse> fotosDoCard(MealResponse meal) {
        return meal.dishes().stream().map(DishResponse::foto).filter(Objects::nonNull).toList();
    }
    private List<UUID> fotosDa(UUID mealId) {
        return jdbc.queryForList("select id from fotos_meal where meal_id = ? order by ordem", UUID.class, mealId);
    }
    private int totalMeals(UUID autor) {
        return jdbc.queryForObject("select count(*) from meals where autor_id = ?", Integer.class, autor);
    }
    private List<String> paralelo(int quantidade, java.util.function.IntFunction<String> tarefa) throws Exception {
        try (var executor = Executors.newFixedThreadPool(quantidade)) {
            var largada = new CountDownLatch(1);
            List<Future<String>> futuros = new ArrayList<>();
            for (int i = 0; i < quantidade; i++) {
                int indice = i;
                futuros.add(executor.submit(() -> { largada.await(); return tarefa.apply(indice); }));
            }
            largada.countDown();
            List<String> resultados = new ArrayList<>();
            for (var futuro : futuros) resultados.add(futuro.get(30, TimeUnit.SECONDS));
            return resultados;
        }
    }
    private HttpResponse<String> http(String metodo, String caminho, String token, String corpo, String chave) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + porta + caminho)).timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json");
        if (token != null) request.header("Authorization", "Bearer " + token);
        if (chave != null) request.header("Idempotency-Key", chave);
        request.method(metodo, corpo == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(corpo));
        try (var client = HttpClient.newHttpClient()) { return client.send(request.build(), HttpResponse.BodyHandlers.ofString()); }
    }
    @TestConfiguration
    static class TestConfig {
        @Bean @Primary RelogioTeste relogioTeste() { return new RelogioTeste(); }
        @Bean @Primary PlacesSimulado placesSimulado() { return new PlacesSimulado(); }
        @Bean @Primary ModeracaoSimulada moderacaoSimulada() { return new ModeracaoSimulada(); }
        @Bean @Primary GeocodificadorSimulado geocodificadorSimulado() { return new GeocodificadorSimulado(); }
        @Bean @Primary EnderecosSimulado enderecosSimulado() { return new EnderecosSimulado(); }
    }
    static class EnderecosSimulado implements ProvedorEnderecos {
        volatile boolean falhar;
        volatile List<SugestaoEndereco> sugestoes = List.of();
        volatile Coordenada local = new Coordenada(-2.4931, -44.2468);
        final AtomicInteger chamadas = new AtomicInteger();
        volatile UUID ultimoToken;
        @Override public List<SugestaoEndereco> sugerirEnderecos(String termo, UUID token) {
            registrar(token);
            return sugestoes;
        }
        @Override public Coordenada localizar(String placeId, UUID token) {
            registrar(token);
            return local;
        }
        private void registrar(UUID token) {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            chamadas.incrementAndGet();
            ultimoToken = token;
            if (falhar) throw PlacesException.indisponivel();
        }
    }
    static class GeocodificadorSimulado implements GeocodificadorReverso {
        volatile boolean falhar;
        volatile EnderecoCurto endereco;
        volatile double[] ultimoPonto;
        final AtomicInteger chamadas = new AtomicInteger();
        @Override public EnderecoCurto endereco(double latitude, double longitude) {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            chamadas.incrementAndGet();
            ultimoPonto = new double[] { latitude, longitude };
            if (falhar) throw PlacesException.indisponivel();
            return endereco;
        }
    }
    private RestauranteResponse selecionar(String placeId) {
        jdbc.update("""
                insert into restaurantes(id,google_place_id,places_validado_em,origem)
                values (?,?,?,'GOOGLE_PLACES') on conflict(google_place_id) do nothing
                """, UUID.randomUUID(), placeId, java.sql.Timestamp.from(clock.instant()));
        return restauranteService.consultar(restaurantes.findByGooglePlaceId(placeId).orElseThrow().getId());
    }
    private CadastroRestauranteRequest cadastroGoogle(String placeId) {
        return new CadastroRestauranteRequest("Próprio " + UUID.randomUUID(), -2.53, -44.30,
                CategoriaRestaurante.RESTAURANTE, placeId, UUID.randomUUID(), Set.of());
    }
    static class ModeracaoSimulada implements ProvedorModeracaoImagem {
        volatile boolean falhar;
        volatile Map<String, String> sinais = Map.of();
        final AtomicInteger chamadas = new AtomicInteger();
        @Override
        public ResultadoProvedor analisar(byte[] conteudo) {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            assertThat(conteudo).isNotEmpty();
            chamadas.incrementAndGet();
            if (falhar) throw ModeracaoException.indisponivel();
            return new ResultadoProvedor("simulado", "1.0", sinais);
        }
    }
    static class PlacesSimulado implements ProvedorRestaurantes {
        volatile boolean falhar;
        final AtomicInteger chamadas = new AtomicInteger();
        volatile UUID ultimoToken;
        static final List<SugestaoLugar> SUGESTOES_PADRAO =
                List.of(new SugestaoLugar("teste_sugestao", "Nome externo simulado", "Nome externo simulado", null));
        volatile List<SugestaoLugar> sugestoes = SUGESTOES_PADRAO;
        @Override public List<SugestaoLugar> sugerir(String termo, UUID token) {
            verificar(token);
            return sugestoes;
        }
        @Override public DadosLugar consultar(String id, UUID token) {
            verificar(token);
            return new DadosLugar(id, List.of(id.startsWith("nao_permitido") ? "school" : "restaurant"));
        }
        /** T05: IDs que a busca "só IDs" devolve para cada nome; nome sem entrada devolve vazio. */
        final Map<String, List<String>> idsPorNome = new ConcurrentHashMap<>();
        final AtomicInteger buscasIds = new AtomicInteger();
        volatile double[] ultimoPonto;
        @Override public List<String> buscarIds(String nome, double latitude, double longitude) {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            buscasIds.incrementAndGet();
            ultimoPonto = new double[] { latitude, longitude };
            if (falhar) throw PlacesException.indisponivel();
            return idsPorNome.getOrDefault(nome, List.of());
        }
        void verificar(UUID token) {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            chamadas.incrementAndGet();
            ultimoToken = token;
            if (falhar) throw PlacesException.indisponivel();
        }
    }
    static class RelogioTeste extends Clock {
        volatile Instant agora = AGORA;
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return Clock.fixed(agora, zone); }
        @Override public Instant instant() { return agora; }
    }
}
