package com.jambuapp.api.foto;

import java.io.IOException;
import java.util.*;
import com.jambuapp.api.comum.RegraNegocioException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@Service
@Transactional(propagation = Propagation.NEVER)
public class FotoService {
    private final FotoTransacionalService transacional;
    private final ProcessadorImagemFoto processador;
    private final ArmazenamentoFotos armazenamento;

    public FotoService(FotoTransacionalService transacional, ProcessadorImagemFoto processador,
            ArmazenamentoFotos armazenamento) {
        this.transacional = transacional;
        this.processador = processador;
        this.armazenamento = armazenamento;
    }

    public FotoResponse enviarPerfil(UUID autorId, MultipartFile arquivo) {
        return enviarPerfilBytes(autorId, lerBytes(arquivo));
    }

    public FotoResponse enviarPerfilBytes(UUID autorId, byte[] bytes) {
        transacional.validarAutor(autorId);
        var imagem = processador.processar(bytes);
        UUID fotoId = UUID.randomUUID();
        String chavePrincipal = chavePrincipal(fotoId);
        String chaveMiniatura = chaveMiniatura(fotoId);

        gravarComRollbackEmFalha(chavePrincipal, imagem.principal(), chaveMiniatura, imagem.miniatura());
        FotoTransacionalService.ResultadoPersistenciaUpload resultado;
        try {
            resultado = transacional.registrarFotoPerfil(autorId, fotoId, chavePrincipal, chaveMiniatura, imagem);
        } catch (RuntimeException ex) {
            apagarSilenciosamente(chavePrincipal);
            apagarSilenciosamente(chaveMiniatura);
            throw ex;
        }
        limparSubstituidas(resultado.substituidas());
        return resultado.resposta();
    }

    /** Capa própria da lista (01/12): foto 1:1, só da dona; a nova substitui a anterior. */
    public FotoResponse enviarCapaLista(UUID autorId, UUID listaId, MultipartFile arquivo) {
        return enviarCapaListaBytes(autorId, listaId, lerBytes(arquivo));
    }

    public FotoResponse enviarCapaListaBytes(UUID autorId, UUID listaId, byte[] bytes) {
        transacional.validarDonaDaLista(autorId, listaId);
        var imagem = processador.processarQuadrada(bytes);
        UUID fotoId = UUID.randomUUID();
        String chavePrincipal = chavePrincipal(fotoId);
        String chaveMiniatura = chaveMiniatura(fotoId);

        gravarComRollbackEmFalha(chavePrincipal, imagem.principal(), chaveMiniatura, imagem.miniatura());
        FotoTransacionalService.ResultadoPersistenciaUpload resultado;
        try {
            resultado = transacional.registrarCapaLista(autorId, listaId, fotoId, chavePrincipal, chaveMiniatura, imagem);
        } catch (RuntimeException ex) {
            apagarSilenciosamente(chavePrincipal);
            apagarSilenciosamente(chaveMiniatura);
            throw ex;
        }
        limparSubstituidas(resultado.substituidas());
        return resultado.resposta();
    }

    public FotoResponse enviarSolta(UUID autorId, MultipartFile arquivo) {
        return enviarSoltaBytes(autorId, lerBytes(arquivo));
    }

    public FotoResponse enviarSoltaBytes(UUID autorId, byte[] bytes) {
        transacional.validarAutor(autorId);
        var imagem = processador.processar(bytes);
        UUID fotoId = UUID.randomUUID();
        String chavePrincipal = chavePrincipal(fotoId);
        String chaveMiniatura = chaveMiniatura(fotoId);

        gravarComRollbackEmFalha(chavePrincipal, imagem.principal(), chaveMiniatura, imagem.miniatura());
        try {
            return transacional.registrarFotoSolta(autorId, fotoId, chavePrincipal, chaveMiniatura, imagem).resposta();
        } catch (RuntimeException ex) {
            apagarSilenciosamente(chavePrincipal);
            apagarSilenciosamente(chaveMiniatura);
            throw ex;
        }
    }

    public FotoResponse consultarStatus(UUID solicitanteId, UUID fotoId) {
        return transacional.consultarStatus(solicitanteId, fotoId);
    }

    public byte[] obterConteudoAprovado(UUID fotoId) {
        return obterConteudoAprovado(fotoId, false);
    }

    public byte[] obterConteudoAprovado(UUID fotoId, boolean miniatura) {
        String chave = transacional.obterChaveAprovadaParaLeitura(fotoId, miniatura);
        return armazenamento.ler(chave);
    }

    public void remover(UUID autorId, UUID fotoId) {
        var removida = transacional.removerPorAutor(autorId, fotoId);
        limparSubstituidas(List.of(removida));
    }

    public void removerFotoPerfilAtual(UUID autorId) {
        transacional.removerFotoPerfilAtual(autorId).ifPresent(f -> limparSubstituidas(List.of(f)));
    }

    public FotoResponse contestar(UUID autorId, UUID fotoId, String motivo) {
        return transacional.contestar(autorId, fotoId, motivo);
    }

    public int limparArquivosExpiradosEOrfaos() {
        transacional.removerSoltasVencidas();
        int removidos = 0;
        var elegiveis = transacional.listarElegiveisParaLimpeza();
        for (var item : elegiveis) {
            apagarSilenciosamente(item.chaveArquivo());
            apagarSilenciosamente(item.chaveMiniatura());
            transacional.marcarArquivosLimpos(item.fotoId());
            removidos++;
        }
        Set<String> retidas = transacional.buscarChavesRetidasNoBanco();
        for (String chaveNoStorage : armazenamento.listarChaves()) {
            if (!retidas.contains(chaveNoStorage)) {
                apagarSilenciosamente(chaveNoStorage);
                removidos++;
            }
        }
        return removidos;
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void limparSubstituidas(List<FotoTransacionalService.FotoSubstituida> itens) {
        for (var item : itens) {
            apagarSilenciosamente(item.chaveArquivo());
            apagarSilenciosamente(item.chaveMiniatura());
            transacional.marcarArquivosLimpos(item.fotoId());
        }
    }

    private void gravarComRollbackEmFalha(String chavePrincipal, byte[] principal, String chaveMiniatura, byte[] miniatura) {
        armazenamento.gravar(chavePrincipal, principal);
        try {
            armazenamento.gravar(chaveMiniatura, miniatura);
        } catch (RuntimeException ex) {
            apagarSilenciosamente(chavePrincipal);
            throw ex;
        }
    }

    private void apagarSilenciosamente(String chave) {
        try {
            armazenamento.apagar(chave);
        } catch (RuntimeException ignored) {
        }
    }

    private static byte[] lerBytes(MultipartFile arquivo) {
        if (arquivo == null || arquivo.isEmpty())
            throw RegraNegocioException.invalido("Envie um arquivo de imagem JPEG ou PNG válido.");
        if (arquivo.getSize() > ProcessadorImagemFoto.LIMITE_UPLOAD_BYTES)
            throw RegraNegocioException.invalido("O arquivo excede o limite de 8 MiB.");
        try {
            return arquivo.getBytes();
        } catch (IOException ex) {
            throw RegraNegocioException.invalido("Não foi possível ler o arquivo enviado.");
        }
    }

    public static String chavePrincipal(UUID fotoId) {
        return "fotos/" + fotoId + "/principal.jpg";
    }

    public static String chaveMiniatura(UUID fotoId) {
        return "fotos/" + fotoId + "/miniatura.jpg";
    }
}
