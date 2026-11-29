package com.global.ct.frameinventory.frame.search;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import org.opensearch.client.opensearch._types.FieldValue;
import org.springframework.stereotype.Component;

@Component
class FrameSearchCursor {

    static final Duration LIFETIME = Duration.ofMinutes(2);
    private static final int MAX_TOKEN_LENGTH = 8192;
    private static final int VERSION = 1;

    private final ObjectMapper json;

    FrameSearchCursor(ObjectMapper json) {
        this.json = json;
    }

    String scope(SearchPort.Criteria query) {
        var values = Arrays.asList(query.q(), query.environments().stream().sorted().toList(),
                query.regions().stream().sorted().toList(), query.statuses().stream().sorted().toList(),
                query.types().stream().sorted().toList(), query.minSchoolDistance(), query.maxSchoolDistance(),
                query.sort());
        try {
            return encode(MessageDigest.getInstance("SHA-256").digest(json.writeValueAsBytes(values)));
        } catch (IOException | NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Could not scope frame search cursor", exception);
        }
    }

    Position decode(String token, String scope, long now) {
        if (token.length() > MAX_TOKEN_LENGTH) {
            throw invalid();
        }
        try {
            var cursor = json.readValue(Base64.getUrlDecoder().decode(token), Token.class);
            if (cursor == null || cursor.version != VERSION || !Objects.equals(cursor.scope, scope)
                    || cursor.expiresAt <= now || cursor.pit == null || cursor.pit.isBlank()
                    || cursor.sort == null || cursor.sort.isEmpty() || cursor.sort.size() > 3) {
                throw invalid();
            }
            List<FieldValue> sort = cursor.sort.stream().map(FrameSearchCursor::sortValue).toList();
            return new Position(cursor.pit, cursor.expiresAt, sort);
        } catch (IOException | IllegalArgumentException exception) {
            throw invalid();
        }
    }

    String encode(String scope, String pit, long expiresAt, List<FieldValue> sort) {
        var values = sort.stream().map(value -> value.isLong()
                ? json.getNodeFactory().numberNode(value.longValue())
                : json.getNodeFactory().numberNode(value.doubleValue())).map(JsonNode.class::cast).toList();
        try {
            return encode(json.writeValueAsBytes(new Token(VERSION, scope, pit, expiresAt, values)));
        } catch (IOException exception) {
            throw new IllegalStateException("Could not encode frame search cursor", exception);
        }
    }

    private static FieldValue sortValue(JsonNode node) {
        if (node == null) {
            throw invalid();
        }
        if (node.isIntegralNumber() && node.canConvertToLong()) {
            return FieldValue.of(node.longValue());
        }
        if (node.isFloatingPointNumber() && Double.isFinite(node.doubleValue())) {
            return FieldValue.of(node.doubleValue());
        }
        throw invalid();
    }

    private static String encode(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static InvalidSearchParameter invalid() {
        return new InvalidSearchParameter("cursor", "The cursor is invalid or expired. Start a fresh search.");
    }

    record Position(String pit, long expiresAt, List<FieldValue> sort) {
    }

    private record Token(int version, String scope, String pit, long expiresAt, List<JsonNode> sort) {
    }
}
