package com.jambuapp.api.foto;

import java.time.Instant;
import java.util.UUID;
import com.jambuapp.api.usuario.Usuario;
import jakarta.persistence.*;

/** Capa própria da lista (01/12): foto 1:1 da dona; a nova tira a anterior, como a foto de perfil. */
@Entity
@Table(name = "fotos_lista")
public class FotoLista extends Foto {
    @Column(name = "lista_id", nullable = false)
    private UUID listaId;
    @Column(name = "lista_ativa_id", unique = true)
    private UUID listaAtivaId;

    protected FotoLista() {}

    public FotoLista(UUID id, Usuario dona, UUID listaId, String chaveArquivo, String chaveMiniatura, String hashConteudo,
            int largura, int altura, int tamanhoBytes, int tamanhoMiniaturaBytes, Instant agora) {
        super(id, dona, chaveArquivo, chaveMiniatura, hashConteudo, largura, altura, tamanhoBytes, tamanhoMiniaturaBytes, agora);
        this.listaId = listaId;
        this.listaAtivaId = listaId;
    }

    @Override
    protected boolean vinculoAtivoParaLeitura() {
        return listaAtivaId != null;
    }

    @Override
    protected void desativarVinculoAtual() {
        this.listaAtivaId = null;
    }

    public UUID getListaId() { return listaId; }
    public UUID getListaAtivaId() { return listaAtivaId; }
}
