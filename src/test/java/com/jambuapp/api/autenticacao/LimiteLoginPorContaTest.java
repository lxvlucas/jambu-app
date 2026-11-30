package com.jambuapp.api.autenticacao;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.time.*;
import java.util.Optional;
import com.jambuapp.api.comum.RegraNegocioException;
import com.jambuapp.api.seguranca.LimiteAutenticacao;
import com.jambuapp.api.usuario.Usuario;
import com.jambuapp.api.usuario.UsuarioRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/** Fronteira: AutenticacaoService.login. Repositórios simulados; nenhum banco envolvido. */
class LimiteLoginPorContaTest {
    final Clock clock = Clock.fixed(Instant.parse("2026-11-30T12:00:00Z"), ZoneOffset.UTC);
    final UsuarioRepository usuarios = mock(UsuarioRepository.class);
    final AuthProperties auth = new AuthProperties(Duration.ofMinutes(15), Duration.ofDays(30), Duration.ofDays(180),
            Duration.ofSeconds(30), Duration.ofMinutes(10), "", "", true, 60, 5);
    final LimiteAutenticacao limite = new LimiteAutenticacao(clock,
            new com.jambuapp.api.comum.JambuProperties(20, 2000, 1000, 2, Duration.ofMinutes(15),
                    java.net.URI.create("http://localhost/api/meals/")), auth);
    final AutenticacaoService service = new AutenticacaoService(usuarios, mock(SessaoRepository.class), new EncoderSimples(),
            clock, auth, mock(TokenAcessoRepository.class), mock(TokenRenovacaoRepository.class), mock(ProtecaoRepeticao.class),
            mock(TransactionTemplate.class), mock(EntityManager.class), JsonMapper.builder().build(), limite);

    @Test
    void contaExistenteEInexistenteRecebemO429NaMesmaTentativa() {
        var ana = mock(Usuario.class);
        when(ana.getSenhaHash()).thenReturn("hash:correta");
        when(usuarios.findByEmail("ana@x.com")).thenReturn(Optional.of(ana));
        when(usuarios.findByEmail("ninguem@x.com")).thenReturn(Optional.empty());

        for (String conta : new String[]{"Ana@X.com ", "ninguem@x.com"}) {
            assertThat(status(conta)).isEqualTo(401);
            assertThat(status(conta)).isEqualTo(401);
            var bloqueio = catchThrowableOfType(RegraNegocioException.class, () -> service.login(new LoginRequest(conta, "errada")));
            assertThat(bloqueio.getStatus().value()).isEqualTo(429);
            assertThat(bloqueio.getCodigo()).isEqualTo("limite_autenticacao");
            assertThat(bloqueio.getRetryAfterSegundos()).isBetween(1L, 900L);
        }
    }

    @Test
    void variacoesDeCaixaEEspacoContamComoAMesmaConta() {
        when(usuarios.findByUsername(anyString())).thenReturn(Optional.empty());
        assertThat(status("ana")).isEqualTo(401);
        assertThat(status(" ANA")).isEqualTo(401);
        assertThat(status("Ana ")).isEqualTo(429);
    }

    @Test
    void contaBloqueadaNaoChegaAoBanco() {
        when(usuarios.findByUsername(anyString())).thenReturn(Optional.empty());
        status("bia"); status("bia");
        clearInvocations(usuarios);
        assertThat(status("bia")).isEqualTo(429);
        verifyNoInteractions(usuarios);
    }

    private int status(String identificador) {
        try { service.login(new LoginRequest(identificador, "errada")); return 200; }
        catch (RegraNegocioException ex) { return ex.getStatus().value(); }
    }

    /** PBKDF2 real leva ~1 s por chamada; aqui só importa certo/errado. */
    private static final class EncoderSimples implements PasswordEncoder {
        @Override public String encode(CharSequence senha) { return "hash:" + senha; }
        @Override public boolean matches(CharSequence senha, String hash) { return hash.equals("hash:" + senha); }
    }
}
