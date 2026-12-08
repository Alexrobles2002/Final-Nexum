
package com.nexum.repository;

import com.nexum.entity.SuscripcionIa;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SuscripcionIaRepository
        extends JpaRepository<SuscripcionIa, UUID> {

    List<SuscripcionIa> findByUsuario_Id(
            UUID usuarioId
    );

    List<SuscripcionIa> findByUsuario_IdAndEstado(
            UUID usuarioId,
            String estado
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT s
        FROM SuscripcionIa s
        WHERE s.id = :id
        """)
    Optional<SuscripcionIa> findByIdForUpdate(
            @Param("id") UUID id
    );
}
