package com.global.ct.frameinventory.frame.persistence;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface FrameLinkJpaRepository extends JpaRepository<FrameLinkEntity, FrameLinkId> {

    @Query("""
            SELECT link
            FROM FrameLinkEntity link
            WHERE link.id.lowerFramePk IN :framePks
               OR link.id.upperFramePk IN :framePks
            """)
    List<FrameLinkEntity> findTouching(@Param("framePks") Collection<Long> framePks);

    @Modifying(flushAutomatically = true)
    @Query("""
            DELETE FROM FrameLinkEntity link
            WHERE link.id.lowerFramePk = :framePk
               OR link.id.upperFramePk = :framePk
            """)
    void deleteTouching(@Param("framePk") long framePk);
}
