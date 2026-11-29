package com.global.ct.frameinventory.common;

import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

@Component
public final class CurrentUser {

    private static final int MAX_LENGTH = 100;

    public String resolve(HttpHeaders headers) {
        List<String> values = headers.getOrEmpty("X-User");
        if (values.isEmpty()) {
            return "anonymous";
        }
        String actor = values.getFirst();
        if (values.size() != 1 || actor == null || actor.isBlank()
                || actor.codePointCount(0, actor.length()) > MAX_LENGTH) {
            throw new InvalidActorException();
        }
        return actor;
    }

    public static final class InvalidActorException extends RuntimeException {
    }
}
