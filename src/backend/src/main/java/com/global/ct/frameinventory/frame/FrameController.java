package com.global.ct.frameinventory.frame;

import com.global.ct.frameinventory.common.MutationActor;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.net.URI;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/api/frames", produces = MediaType.APPLICATION_JSON_VALUE)
class FrameController {

    private final FrameService frames;
    private final MutationActor actors;

    FrameController(FrameService frames, MutationActor actors) {
        this.frames = frames;
        this.actors = actors;
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<FrameResponse> create(
            @RequestHeader HttpHeaders headers,
            @Valid @RequestBody CreateFrameRequest request) {
        String actor = actors.require(headers);
        Frame frame = frames.create(request.toCommand(), actor);
        return ResponseEntity.created(URI.create("/api/frames/" + frame.frameId()))
                .eTag(FrameEntityTags.forFrame(frame))
                .body(FrameResponse.from(frame));
    }

    @GetMapping("/{frameId}")
    ResponseEntity<FrameResponse> get(@PathVariable @Positive long frameId) {
        Frame frame = frames.get(frameId);
        return ResponseEntity.ok().eTag(FrameEntityTags.forFrame(frame)).body(FrameResponse.from(frame));
    }

    @PutMapping(path = "/{frameId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    FrameResponse replace(
            @PathVariable @Positive long frameId,
            @RequestHeader HttpHeaders headers,
            @Valid @RequestBody ReplaceFrameRequest request) {
        String actor = actors.require(headers);
        var acceptedVersions = FrameEntityTags.acceptedVersions(frameId, headers.getOrEmpty(HttpHeaders.IF_MATCH));
        Frame frame = frames.replace(frameId, acceptedVersions, request.toCommand(), actor);
        return FrameResponse.from(frame);
    }

}
