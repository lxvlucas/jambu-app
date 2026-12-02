package com.jambuapp.api.foto;

import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FotoListaRepository extends JpaRepository<FotoLista, UUID> {
    Optional<FotoLista> findByListaAtivaId(UUID listaId);
    List<FotoLista> findByListaAtivaIdInAndStatus(Collection<UUID> listaIds, StatusModeracaoFoto status);

    /** Dona da lista, com a linha travada: duas trocas de capa ao mesmo tempo não deixam duas capas atuais. */
    @Query(value = "select dono_id from listas where id = :id for update", nativeQuery = true)
    Optional<UUID> travarDonaDaLista(@Param("id") UUID listaId);

    @Query(value = "select dono_id from listas where id = :id", nativeQuery = true)
    Optional<UUID> donaDaLista(@Param("id") UUID listaId);
}
