package com.global.ct.frameinventory.frame.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface FrameJpaRepository extends JpaRepository<FrameEntity, Long> {

    @Query("""
            SELECT DISTINCT frame
            FROM FrameEntity frame
            LEFT JOIN FETCH frame.externalReferences
            LEFT JOIN FETCH frame.frameFormat.formatDefinition
            WHERE frame.frameId = :frameId
            """)
    Optional<FrameEntity> findAggregateByFrameId(@Param("frameId") long frameId);

    @Query("""
            SELECT DISTINCT frame
            FROM FrameEntity frame
            LEFT JOIN FETCH frame.externalReferences
            LEFT JOIN FETCH frame.frameFormat.formatDefinition
            WHERE frame.frameId IN :frameIds
            ORDER BY frame.frameId
            """)
    List<FrameEntity> findAggregatesByFrameIds(@Param("frameIds") Collection<Long> frameIds);

    @Query("""
            SELECT frame.frameId
            FROM FrameEntity frame
            WHERE frame.frameId > :after
            ORDER BY frame.frameId
            """)
    List<Long> findFrameIdsAfter(@Param("after") long after, Pageable pageable);
}
