package com.global.ct.frameinventory.importing.persistence;

import com.global.ct.frameinventory.importing.ImportJobStatus;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface ImportJobJpaRepository extends JpaRepository<ImportJobEntity, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT job FROM ImportJobEntity job WHERE job.id = :id")
    Optional<ImportJobEntity> findLockedById(@Param("id") long id);

    List<ImportJobEntity> findByStatusIn(Collection<ImportJobStatus> statuses);
}
