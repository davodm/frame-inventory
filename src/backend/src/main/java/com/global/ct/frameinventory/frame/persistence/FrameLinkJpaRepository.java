package com.global.ct.frameinventory.frame.persistence;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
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

    @Query(value = """
            SELECT peer.frame_id
            FROM frame source
            JOIN frame_link link ON link.lower_frame_pk = source.id OR link.upper_frame_pk = source.id
            JOIN frame peer ON peer.id = CASE
                WHEN link.lower_frame_pk = source.id THEN link.upper_frame_pk ELSE link.lower_frame_pk END
            WHERE source.frame_id = :frameId
            """, nativeQuery = true)
    List<Long> findPeerBusinessIds(@Param("frameId") long frameId);

    @Query(value = """
            SELECT source.frame_id AS frameId, peer.frame_id AS peerId
            FROM frame source
            JOIN frame_link link ON link.lower_frame_pk = source.id OR link.upper_frame_pk = source.id
            JOIN frame peer ON peer.id = CASE
                WHEN link.lower_frame_pk = source.id THEN link.upper_frame_pk ELSE link.lower_frame_pk END
            WHERE source.frame_id IN (:frameIds)
            """, nativeQuery = true)
    List<PeerBusinessIds> findTouchingByBusinessIds(@Param("frameIds") Collection<Long> frameIds);

    interface PeerBusinessIds {
        long getFrameId();

        long getPeerId();
    }
}
