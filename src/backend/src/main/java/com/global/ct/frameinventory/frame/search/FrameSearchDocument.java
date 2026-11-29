package com.global.ct.frameinventory.frame.search;

import com.global.ct.frameinventory.frame.DisplayType;
import com.global.ct.frameinventory.frame.Frame;
import com.global.ct.frameinventory.frame.FrameEnvironment;
import com.global.ct.frameinventory.frame.FrameExternalReference;
import com.global.ct.frameinventory.frame.FrameStatus;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

record FrameSearchDocument(long frameId, String frameIdKeyword, long version, String description,
                           FrameStatus status, String siteName, String address, String town,
                           String region, String postcode, String postcodeNormalized,
                           FrameEnvironment environment, DisplayType type, String formatCode,
                           Integer distanceToClosestSchool, Instant updatedAt, long updatedAtMicros,
                           List<String> externalReferences) {

    static FrameSearchDocument from(Frame frame) {
        var location = frame.location();
        Instant updatedAt = frame.updatedAt();
        return new FrameSearchDocument(frame.frameId(), Long.toString(frame.frameId()), frame.version(),
                frame.description(), frame.status(), location.siteName(), location.address(), location.town(),
                location.region(), location.postcode(), normalizePostcode(location.postcode()),
                location.environment(), frame.format().displayType(), frame.format().formatCode(),
                location.distanceToClosestSchool(), updatedAt,
                updatedAt.getEpochSecond() * 1_000_000L + updatedAt.getNano() / 1_000,
                frame.externalReferences().stream().map(FrameExternalReference::value).sorted().toList());
    }

    static String normalizePostcode(String postcode) {
        return postcode == null ? null : postcode.replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
    }

    SearchPort.Summary summary() {
        return new SearchPort.Summary(frameId, description, status, siteName, address, town, region,
                postcode, environment, type, formatCode, distanceToClosestSchool, updatedAt, version);
    }
}
