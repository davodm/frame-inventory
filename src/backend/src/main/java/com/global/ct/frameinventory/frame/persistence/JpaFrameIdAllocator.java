package com.global.ct.frameinventory.frame.persistence;

import com.global.ct.frameinventory.frame.FrameIdAllocator;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
class JpaFrameIdAllocator implements FrameIdAllocator {

    private final EntityManager entityManager;

    JpaFrameIdAllocator(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    @Transactional
    public long nextFrameId() {
        Number value = (Number) entityManager
                .createNativeQuery("SELECT NEXT VALUE FOR frame_business_id_seq")
                .getSingleResult();
        return value.longValue();
    }
}
