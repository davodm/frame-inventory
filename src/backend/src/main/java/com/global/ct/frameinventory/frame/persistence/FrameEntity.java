package com.global.ct.frameinventory.frame.persistence;

import com.global.ct.frameinventory.frame.FrameStatus;
import com.global.ct.frameinventory.frame.FrameExternalReference;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PrimaryKeyJoinColumn;
import jakarta.persistence.SecondaryTable;
import jakarta.persistence.SecondaryTables;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.hibernate.annotations.SecondaryRow;

@Entity
@Table(name = "frame")
@SecondaryTables({
    @SecondaryTable(
            name = "frame_location",
            pkJoinColumns = @PrimaryKeyJoinColumn(name = "frame_pk", referencedColumnName = "id")),
    @SecondaryTable(
            name = "frame_format",
            pkJoinColumns = @PrimaryKeyJoinColumn(name = "frame_pk", referencedColumnName = "id")),
    @SecondaryTable(
            name = "frame_commercial",
            pkJoinColumns = @PrimaryKeyJoinColumn(name = "frame_pk", referencedColumnName = "id"))
})
@SecondaryRow(table = "frame_location", optional = false)
@SecondaryRow(table = "frame_format", optional = false)
@SecondaryRow(table = "frame_commercial", optional = false)
class FrameEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "frame_id", nullable = false, updatable = false)
    private long frameId;

    @Column(length = 500)
    private String description;

    @Column(nullable = false, length = 32)
    @Enumerated(EnumType.STRING)
    private FrameStatus status;

    @Column(name = "status_reason", length = 500)
    private String statusReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(nullable = false)
    private Long version;

    @Embedded
    private FrameLocationEmbeddable location = new FrameLocationEmbeddable();

    @Embedded
    private FrameFormatEmbeddable frameFormat = new FrameFormatEmbeddable();

    @Embedded
    private FrameCommercialEmbeddable commercial = new FrameCommercialEmbeddable();

    @OneToMany(
            mappedBy = "frame",
            cascade = CascadeType.ALL,
            orphanRemoval = true,
            fetch = FetchType.LAZY)
    @OrderBy("system ASC, type ASC")
    private List<FrameExternalReferenceEntity> externalReferences = new ArrayList<>();

    protected FrameEntity() {
    }

    Long getId() {
        return id;
    }

    boolean isNew() {
        return id == null;
    }

    long getFrameId() {
        return frameId;
    }

    void setFrameId(long frameId) {
        this.frameId = frameId;
    }

    String getDescription() {
        return description;
    }

    void setDescription(String description) {
        this.description = description;
    }

    FrameStatus getStatus() {
        return status;
    }

    void setStatus(FrameStatus status) {
        this.status = status;
    }

    String getStatusReason() {
        return statusReason;
    }

    void setStatusReason(String statusReason) {
        this.statusReason = statusReason;
    }

    Instant getCreatedAt() {
        return createdAt;
    }

    void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    Instant getUpdatedAt() {
        return updatedAt;
    }

    void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    long getVersion() {
        return version == null ? 0 : version;
    }

    FrameLocationEmbeddable getLocation() {
        return location;
    }

    void setLocation(FrameLocationEmbeddable location) {
        this.location = location;
    }

    FrameFormatEmbeddable getFrameFormat() {
        return frameFormat;
    }

    void setFrameFormat(FrameFormatEmbeddable frameFormat) {
        this.frameFormat = frameFormat;
    }

    FrameCommercialEmbeddable getCommercial() {
        return commercial;
    }

    void setCommercial(FrameCommercialEmbeddable commercial) {
        this.commercial = commercial;
    }

    List<FrameExternalReferenceEntity> getExternalReferences() {
        return externalReferences;
    }

    void reconcileExternalReferences(List<FrameExternalReference> desiredReferences) {
        Map<ExternalReferenceKey, FrameExternalReferenceEntity> existingByKey =
                new HashMap<>();
        for (FrameExternalReferenceEntity existing : externalReferences) {
            existingByKey.put(
                    new ExternalReferenceKey(existing.getSystem(), existing.getType()),
                    existing);
        }

        Set<ExternalReferenceKey> desiredKeys = new HashSet<>();
        for (FrameExternalReference desired : desiredReferences) {
            ExternalReferenceKey key =
                    new ExternalReferenceKey(desired.system(), desired.type());
            if (!desiredKeys.add(key)) {
                throw new IllegalArgumentException(
                        "Duplicate external reference kind: " + key);
            }
            FrameExternalReferenceEntity existing = existingByKey.get(key);
            if (existing == null) {
                externalReferences.add(new FrameExternalReferenceEntity(
                        this, desired.system(), desired.type(), desired.value()));
            } else {
                existing.setValue(desired.value());
            }
        }
        externalReferences.removeIf(existing -> !desiredKeys.contains(
                new ExternalReferenceKey(existing.getSystem(), existing.getType())));
    }

    private record ExternalReferenceKey(
            com.global.ct.frameinventory.frame.ExternalSystem system,
            com.global.ct.frameinventory.frame.ExternalReferenceType type) {
    }
}
