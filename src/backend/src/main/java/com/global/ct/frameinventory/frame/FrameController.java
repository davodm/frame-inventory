package com.global.ct.frameinventory.frame;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.net.URI;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/api/frames", produces = MediaType.APPLICATION_JSON_VALUE)
class FrameController {

    private final FrameService frames;

    FrameController(FrameService frames) {
        this.frames = frames;
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<FrameResponse> create(
            @RequestHeader HttpHeaders headers,
            @Valid @RequestBody CreateFrameRequest request) {
        String actor = requireActor(headers.getOrEmpty("X-User"));
        Frame frame = frames.create(request.toCommand(), actor);
        return ResponseEntity.created(URI.create("/api/frames/" + frame.frameId()))
                .eTag(entityTag(frame))
                .body(FrameResponse.from(frame));
    }

    @GetMapping("/{frameId}")
    ResponseEntity<FrameResponse> get(@PathVariable @Positive long frameId) {
        Frame frame = frames.get(frameId);
        return ResponseEntity.ok().eTag(entityTag(frame)).body(FrameResponse.from(frame));
    }

    private static String requireActor(List<String> values) {
        if (values.size() != 1 || values.getFirst().isBlank() || values.getFirst().length() > 128) {
            throw new InvalidActorException();
        }
        return values.getFirst();
    }

    private static String entityTag(Frame frame) {
        return "\"frame-%d-v%d\"".formatted(frame.frameId(), frame.version());
    }

    static class InvalidActorException extends RuntimeException {
    }
}
