package com.global.ct.frameinventory.frame.persistence;

import com.global.ct.frameinventory.frame.FrameVersion;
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

    boolean existsByFrameId(long frameId);

    List<FrameEntity> findByFrameIdIn(Collection<Long> frameIds);

    @Query("SELECT frame.frameId FROM FrameEntity frame WHERE frame.frameId IN :frameIds")
    List<Long> findExistingFrameIds(@Param("frameIds") Collection<Long> frameIds);

    @Query(value = "SELECT version FROM frame WHERE frame_id = :frameId FOR UPDATE", nativeQuery = true)
    Optional<Long> lockVersionByFrameId(@Param("frameId") long frameId);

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

    @Query("""
            SELECT new com.global.ct.frameinventory.frame.FrameVersion(frame.frameId, frame.version)
            FROM FrameEntity frame
            ORDER BY frame.frameId
            """)
    List<FrameVersion> findVersions();

    @Query(value = """
            SELECT DISTINCT region COLLATE utf8mb4_nopad_bin AS region,
                            town COLLATE utf8mb4_nopad_bin AS town
            FROM frame_location
            WHERE region IS NOT NULL OR town IS NOT NULL
            """, nativeQuery = true)
    List<LocationValues> findDistinctLocationValues();

    interface LocationValues {

        String getRegion();

        String getTown();
    }
}
