package com.global.ct.frameinventory.frame;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;

@Service
class FrameService {

    private final FrameStore store;
    private final FrameIdAllocator idAllocator;

    FrameService(FrameStore store, FrameIdAllocator idAllocator) {
        this.store = store;
        this.idAllocator = idAllocator;
    }

    Frame create(WriteFrame command, String actor) {
        if (command.status() != FrameStatus.DRAFT) {
            throw new FrameValidationException("status", "DRAFT_REQUIRED", "must be DRAFT on create");
        }
        List<FrameExternalReference> references = validateExternalReferences(command.externalReferences());
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        Frame draft = new Frame(idAllocator.nextFrameId(), command.description(), FrameStatus.DRAFT,
                command.statusReason(), now, now, 0, command.location(), command.format(),
                command.commercial(), references, Set.of());
        FrameChangeDraft change = new FrameChangeDraft(FrameChangeType.CREATED, FrameChangeSource.UI,
                actor, now, null, List.of(new FieldChange("frame", null, "created")));
        return store.save(new FrameWrite(draft, change));
    }

    Frame get(long frameId) {
        return store.findByFrameId(frameId).orElseThrow(() -> new FrameNotFoundException(frameId));
    }

    Frame replace(long frameId, Set<Long> acceptedVersions, WriteFrame command, String actor) {
        Frame current = get(frameId);
        if (!acceptedVersions.contains(current.version())) {
            throw new FrameVersionConflictException(frameId);
        }
        validateReplacementStatus(current.status(), command);
        List<FrameExternalReference> references = validateExternalReferences(command.externalReferences());
        Instant updatedAt = nextUpdateTime(current.updatedAt());
        Frame replacement = new Frame(frameId, command.description(), current.status(),
                command.statusReason(), current.createdAt(), updatedAt, current.version(),
                command.location(), command.format(), command.commercial(), references, current.linkedFrameIds());
        List<FieldChange> fieldChanges = FrameFieldChanges.between(current, replacement);
        if (fieldChanges.isEmpty()) {
            return current;
        }
        FrameChangeDraft change = new FrameChangeDraft(FrameChangeType.UPDATED, FrameChangeSource.UI,
                actor, updatedAt, null, fieldChanges);
        return store.save(new FrameWrite(replacement, change));
    }

    private static void validateReplacementStatus(FrameStatus current, WriteFrame command) {
        if (command.status() != current) {
            throw new FrameValidationException("status", "STATUS_CHANGE_UNSUPPORTED",
                    "must match the current status");
        }
        boolean reasonRequired = switch (current) {
            case PENDING, MAINTENANCE, BLOCKED -> true;
            case LIVE, DRAFT -> false;
        };
        if (reasonRequired && (command.statusReason() == null || command.statusReason().isBlank())) {
            throw new FrameValidationException("statusReason", "REQUIRED_FOR_STATUS",
                    "must be nonblank for " + current);
        }
    }

    private static Instant nextUpdateTime(Instant previous) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        // A changed timestamp dirties the root row even for an External Reference-only edit.
        return now.isAfter(previous) ? now : previous.plus(1, ChronoUnit.MICROS);
    }

    private static List<FrameExternalReference> validateExternalReferences(
            List<ExternalReferenceInput> inputs) {
        List<FrameExternalReference> references = new ArrayList<>();
        Set<ReferenceKind> kinds = new HashSet<>();
        for (int index = 0; index < inputs.size(); index++) {
            ExternalReferenceInput input = inputs.get(index);
            String field = "externalReferences[" + index + "].type";
            try {
                references.add(new FrameExternalReference(input.system(), input.type(), input.value()));
            } catch (IllegalArgumentException exception) {
                throw new FrameValidationException(field, "INVALID_REFERENCE_KIND",
                        "must be valid for the external system");
            }
            if (!kinds.add(new ReferenceKind(input.system(), input.type()))) {
                throw new FrameValidationException(field, "DUPLICATE_REFERENCE_KIND",
                        "must be unique within its external system");
            }
        }
        return references;
    }

    record WriteFrame(
            String description,
            FrameStatus status,
            String statusReason,
            FrameLocation location,
            FrameFormat format,
            FrameCommercial commercial,
            List<ExternalReferenceInput> externalReferences) {
    }

    record ExternalReferenceInput(ExternalSystem system, ExternalReferenceType type, String value) {
    }

    private record ReferenceKind(ExternalSystem system, ExternalReferenceType type) {
    }
}
