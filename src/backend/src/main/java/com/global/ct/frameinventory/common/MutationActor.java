package com.global.ct.frameinventory.common;

import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

@Component
public final class MutationActor {

    public String require(HttpHeaders headers) {
        List<String> values = headers.getOrEmpty("X-User");
        if (values.size() != 1 || values.getFirst() == null
                || values.getFirst().isBlank() || values.getFirst().length() > 128) {
            throw new ActorRequiredException();
        }
        return values.getFirst();
    }

    public static final class ActorRequiredException extends RuntimeException {
    }
}
