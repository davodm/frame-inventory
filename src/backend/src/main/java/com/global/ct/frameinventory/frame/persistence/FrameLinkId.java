package com.global.ct.frameinventory.frame.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;

@Embeddable
class FrameLinkId implements Serializable {

    @Column(name = "lower_frame_pk")
    private Long lowerFramePk;

    @Column(name = "upper_frame_pk")
    private Long upperFramePk;

    protected FrameLinkId() {
    }

    FrameLinkId(long firstFramePk, long secondFramePk) {
        this.lowerFramePk = Math.min(firstFramePk, secondFramePk);
        this.upperFramePk = Math.max(firstFramePk, secondFramePk);
    }

    long getLowerFramePk() {
        return lowerFramePk;
    }

    long getUpperFramePk() {
        return upperFramePk;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof FrameLinkId that)) {
            return false;
        }
        return Objects.equals(lowerFramePk, that.lowerFramePk)
                && Objects.equals(upperFramePk, that.upperFramePk);
    }

    @Override
    public int hashCode() {
        return Objects.hash(lowerFramePk, upperFramePk);
    }
}
