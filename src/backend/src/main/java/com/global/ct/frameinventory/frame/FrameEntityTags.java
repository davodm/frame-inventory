package com.global.ct.frameinventory.frame;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

final class FrameEntityTags {

    // ETag content can contain commas. A separator only ends a tag after its closing quote.
    private static final Pattern LIST_ELEMENT =
            Pattern.compile("[ \\t]*(?:(W/)?\"([\\x21\\x23-\\x7E\\x80-\\xFF]*)\"[ \\t]*)?(?:,|\\z)");

    private FrameEntityTags() {
    }

    static String forFrame(Frame frame) {
        return "\"" + prefix(frame.frameId()) + frame.version() + "\"";
    }

    static Set<Long> acceptedVersions(long frameId, List<String> headerValues) {
        if (headerValues.isEmpty()) {
            throw new MissingIfMatchException();
        }

        String header = String.join(",", headerValues);
        var matcher = LIST_ELEMENT.matcher(header);
        boolean foundTag = false;
        String prefix = prefix(frameId);
        Set<Long> versions = new HashSet<>();
        for (int offset = 0; offset < header.length(); offset = matcher.end()) {
            if (!matcher.region(offset, header.length()).lookingAt()) {
                throw new InvalidIfMatchException();
            }
            String tag = matcher.group(2);
            if (tag != null) {
                foundTag = true;
                if (matcher.group(1) == null && tag.startsWith(prefix)) {
                    addVersion(tag.substring(prefix.length()), versions);
                }
            }
        }
        if (!foundTag) {
            throw new InvalidIfMatchException();
        }
        return versions;
    }

    private static String prefix(long frameId) {
        return "frame-" + frameId + "-v";
    }

    private static void addVersion(String value, Set<Long> versions) {
        try {
            long version = Long.parseLong(value);
            if (version >= 0 && Long.toString(version).equals(value)) {
                versions.add(version);
            }
        } catch (NumberFormatException ignored) {
            // The tag can be valid HTTP syntax while matching no frame version.
        }
    }

    static class MissingIfMatchException extends RuntimeException {
    }

    static class InvalidIfMatchException extends RuntimeException {
    }
}
