package com.global.ct.frameinventory.frame.persistence;

import com.global.ct.frameinventory.frame.ExternalReferenceType;
import com.global.ct.frameinventory.frame.ExternalSystem;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "frame_external_reference")
class FrameExternalReferenceEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "frame_pk", nullable = false)
    private FrameEntity frame;

    @Column(name = "external_system", nullable = false, length = 32)
    @Enumerated(EnumType.STRING)
    private ExternalSystem system;

    @Column(name = "reference_type", nullable = false, length = 32)
    @Enumerated(EnumType.STRING)
    private ExternalReferenceType type;

    @Column(name = "reference_value", nullable = false, length = 128)
    private String value;

    protected FrameExternalReferenceEntity() {
    }

    FrameExternalReferenceEntity(
            FrameEntity frame,
            ExternalSystem system,
            ExternalReferenceType type,
            String value) {
        this.frame = frame;
        this.system = system;
        this.type = type;
        this.value = value;
    }

    ExternalSystem getSystem() {
        return system;
    }

    ExternalReferenceType getType() {
        return type;
    }

    String getValue() {
        return value;
    }

    void setValue(String value) {
        this.value = value;
    }
}
