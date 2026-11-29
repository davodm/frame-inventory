package com.global.ct.frameinventory.frame.persistence;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "frame_link")
class FrameLinkEntity {

    @EmbeddedId
    private FrameLinkId id;

    protected FrameLinkEntity() {
    }

    FrameLinkEntity(long firstFramePk, long secondFramePk) {
        this.id = new FrameLinkId(firstFramePk, secondFramePk);
    }

    FrameLinkId getId() {
        return id;
    }
}
