package com.global.ct.frameinventory.frame.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface FrameChangeJpaRepository extends JpaRepository<FrameChangeEntity, Long> {

    @Query("""
            SELECT change
            FROM FrameChangeEntity change
            JOIN FETCH change.frame frame
            WHERE frame.frameId = :frameId
            ORDER BY change.changedAt DESC, change.id DESC
            """)
    List<FrameChangeEntity> findHistory(@Param("frameId") long frameId);
}
