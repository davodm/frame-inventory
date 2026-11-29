package com.global.ct.frameinventory.frame.persistence;

import com.global.ct.frameinventory.frame.FrameChangeSource;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface FrameChangeJpaRepository extends JpaRepository<FrameChangeEntity, Long> {

    @Query("""
            SELECT change
            FROM FrameChangeEntity change
            WHERE change.frame.frameId = :frameId
              AND (:source IS NULL OR change.source = :source)
              AND (:beforeTime IS NULL OR change.changedAt < :beforeTime
                  OR (change.changedAt = :beforeTime AND change.id < :beforeId))
            ORDER BY change.changedAt DESC, change.id DESC
            """)
    List<FrameChangeEntity> findHistory(
            @Param("frameId") long frameId,
            @Param("source") FrameChangeSource source,
            @Param("beforeTime") Instant beforeTime,
            @Param("beforeId") Long beforeId,
            Pageable pageable);
}
