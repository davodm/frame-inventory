package com.global.ct.frameinventory.frame.persistence;

import com.global.ct.frameinventory.frame.FrameChangeSource;
import com.global.ct.frameinventory.frame.FrameChangeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Lob;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "frame_change")
class FrameChangeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "frame_pk", nullable = false)
    private FrameEntity frame;

    @Column(name = "frame_version", nullable = false)
    private long frameVersion;

    @Column(name = "change_type", nullable = false, length = 16)
    @Enumerated(EnumType.STRING)
    private FrameChangeType type;

    @Column(name = "change_source", nullable = false, length = 16)
    @Enumerated(EnumType.STRING)
    private FrameChangeSource source;

    @Column(nullable = false, length = 128)
    private String actor;

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt;

    @Column(name = "import_job_id")
    private Long importJobId;

    @Lob
    @Column(name = "field_changes", nullable = false, columnDefinition = "LONGTEXT")
    private String fieldChanges;

    protected FrameChangeEntity() {
    }

    FrameChangeEntity(
            FrameEntity frame,
            long frameVersion,
            FrameChangeType type,
            FrameChangeSource source,
            String actor,
            Instant changedAt,
            Long importJobId,
            String fieldChanges) {
        this.frame = frame;
        this.frameVersion = frameVersion;
        this.type = type;
        this.source = source;
        this.actor = actor;
        this.changedAt = changedAt;
        this.importJobId = importJobId;
        this.fieldChanges = fieldChanges;
    }

    long getId() {
        return id;
    }

    long getFrameVersion() {
        return frameVersion;
    }

    long getBusinessFrameId() {
        return frame.getFrameId();
    }

    FrameChangeType getType() {
        return type;
    }

    FrameChangeSource getSource() {
        return source;
    }

    String getActor() {
        return actor;
    }

    Instant getChangedAt() {
        return changedAt;
    }

    Long getImportJobId() {
        return importJobId;
    }

    String getFieldChanges() {
        return fieldChanges;
    }
}
