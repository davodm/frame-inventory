package com.global.ct.frameinventory.frame;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class FrameWriteRules {

    private FrameWriteRules() {
    }

    public static List<Violation> violations(FrameWriteInput input) {
        List<Violation> violations = new ArrayList<>();
        FrameStatus status = input.status();
        if (requiresReason(status) && (input.statusReason() == null || input.statusReason().isBlank())) {
            violations.add(new Violation(
                    "statusReason", "REQUIRED_FOR_STATUS", "must be nonblank for " + status));
        }

        Set<ReferenceKind> kinds = new HashSet<>();
        List<FrameWriteInput.ExternalReference> references = input.externalReferences();
        for (int index = 0; index < references.size(); index++) {
            FrameWriteInput.ExternalReference reference = references.get(index);
            String field = "externalReferences[" + index + "].type";
            if (reference.system() != null && reference.type() != null
                    && !FrameExternalReference.isValidKind(reference.system(), reference.type())) {
                violations.add(new Violation(
                        field, "INVALID_REFERENCE_KIND", "must be valid for the external system"));
            } else if (reference.system() != null && reference.type() != null
                    && !kinds.add(new ReferenceKind(reference.system(), reference.type()))) {
                violations.add(new Violation(
                        field, "DUPLICATE_REFERENCE_KIND", "must be unique within its external system"));
            }
        }
        return List.copyOf(violations);
    }

    private static boolean requiresReason(FrameStatus status) {
        if (status == null) {
            return false;
        }
        return switch (status) {
            case PENDING, MAINTENANCE, BLOCKED -> true;
            case LIVE, DRAFT -> false;
        };
    }

    public record Violation(String field, String code, String message) {
    }

    private record ReferenceKind(ExternalSystem system, ExternalReferenceType type) {
    }
}
