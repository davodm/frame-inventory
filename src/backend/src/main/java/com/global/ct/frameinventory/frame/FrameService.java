package com.global.ct.frameinventory.frame;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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

    Frame create(FrameWriteInput command, String actor) {
        if (command.status() != FrameStatus.DRAFT) {
            throw new FrameValidationException("status", "DRAFT_REQUIRED", "must be DRAFT on create");
        }
        validateCommonRules(command);
        List<FrameExternalReference> references = externalReferences(command.externalReferences());
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        Frame draft = new Frame(idAllocator.nextFrameId(), command.description(), FrameStatus.DRAFT,
                command.statusReason(), now, now, 0, command.domainLocation(), command.domainFormat(),
                command.domainCommercial(), references, Set.of());
        FrameChangeDraft change = new FrameChangeDraft(FrameChangeType.CREATED, FrameChangeSource.UI,
                actor, now, null, ChangeDetector.detect(FrameSnapshot.empty(), FrameSnapshot.from(draft)));
        return store.save(new FrameWrite(draft, change));
    }

    Frame get(long frameId) {
        return store.findByFrameId(frameId).orElseThrow(() -> new FrameNotFoundException(frameId));
    }

    List<FrameChange> history(long frameId, FrameChangeSource source, FrameStore.HistoryPosition before, int limit) {
        if (!store.existsByFrameId(frameId)) {
            throw new FrameNotFoundException(frameId);
        }
        return store.findHistory(frameId, source, before, limit);
    }

    Frame replace(long frameId, Set<Long> acceptedVersions, FrameWriteInput command, String actor) {
        Frame current = get(frameId);
        if (!acceptedVersions.contains(current.version())) {
            throw new FrameVersionConflictException(frameId);
        }
        validateReplacementStatus(current.status(), command);
        validateCommonRules(command);
        List<FrameExternalReference> references = externalReferences(command.externalReferences());
        Instant updatedAt = nextUpdateTime(current.updatedAt());
        Frame replacement = new Frame(frameId, command.description(), current.status(),
                command.statusReason(), current.createdAt(), updatedAt, current.version(),
                command.domainLocation(), command.domainFormat(), command.domainCommercial(),
                references, current.linkedFrameIds());
        if (EditableState.from(current).equals(EditableState.from(replacement))) {
            return current;
        }
        FrameChangeDraft change = new FrameChangeDraft(FrameChangeType.UPDATED, FrameChangeSource.UI,
                actor, updatedAt, null, ChangeDetector.detect(FrameSnapshot.from(current), FrameSnapshot.from(replacement)));
        return store.save(new FrameWrite(replacement, change));
    }

    private static void validateReplacementStatus(FrameStatus current, FrameWriteInput command) {
        if (command.status() != current) {
            throw new FrameValidationException("status", "STATUS_CHANGE_UNSUPPORTED",
                    "must match the current status");
        }
    }

    private static Instant nextUpdateTime(Instant previous) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        // A changed timestamp dirties the root row even for an External Reference-only edit.
        return now.isAfter(previous) ? now : previous.plus(1, ChronoUnit.MICROS);
    }

    private static void validateCommonRules(FrameWriteInput input) {
        List<FrameWriteRules.Violation> violations = FrameWriteRules.violations(input);
        if (!violations.isEmpty()) {
            FrameWriteRules.Violation violation = violations.getFirst();
            throw new FrameValidationException(violation.field(), violation.code(), violation.message());
        }
    }

    private static List<FrameExternalReference> externalReferences(
            List<FrameWriteInput.ExternalReference> inputs) {
        return inputs.stream()
                .map(input -> new FrameExternalReference(input.system(), input.type(), input.value()))
                .toList();
    }

    private record EditableState(
            String description,
            String statusReason,
            FrameLocation location,
            FrameFormat format,
            FrameCommercial commercial,
            Set<FrameExternalReference> references) {

        private static EditableState from(Frame frame) {
            FrameFormat format = frame.format();
            FrameCommercial commercial = frame.commercial();
            return new EditableState(
                    frame.description(), frame.statusReason(), frame.location(),
                    new FrameFormat(format.formatCode(), null, format.displayType(), format.illuminationTypeId(),
                            format.numberOfSlots(), format.sizeCode(), format.aspectRatioCode(), format.pixelHeight(),
                            format.pixelWidth(), format.sizeClass()),
                    new FrameCommercial(numericValue(commercial.impactWeight()),
                            numericValue(commercial.productionRateCard()), commercial.pricingGrade(), commercial.premium()),
                    Set.copyOf(frame.externalReferences()));
        }

        private static BigDecimal numericValue(BigDecimal value) {
            return value == null ? null : value.stripTrailingZeros();
        }
    }
}
