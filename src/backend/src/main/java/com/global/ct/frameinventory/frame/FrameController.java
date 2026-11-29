package com.global.ct.frameinventory.frame;

import com.global.ct.frameinventory.common.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.net.URI;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/api/frames", produces = MediaType.APPLICATION_JSON_VALUE)
class FrameController {

    private final FrameService frames;
    private final FrameSearchService search;
    private final CurrentUser currentUser;

    FrameController(FrameService frames, CurrentUser currentUser, FrameSearchService search) {
        this.frames = frames;
        this.currentUser = currentUser;
        this.search = search;
    }

    @GetMapping
    FrameSearchResponse search(
            @RequestParam(name = "q", required = false) @Size(max = FrameSearchParameters.MAX_QUERY_LENGTH) String q,
            @RequestParam(name = "limit", required = false) @Min(1) @Max(FrameSearchParameters.MAX_LIMIT) Integer limit,
            @RequestParam(name = "minSchoolDistance", required = false) @PositiveOrZero Integer minSchoolDistance,
            @RequestParam(name = "maxSchoolDistance", required = false) @PositiveOrZero Integer maxSchoolDistance,
            @RequestParam MultiValueMap<String, String> params) {
        var query = FrameSearchParameters.parse(q, limit, minSchoolDistance, maxSchoolDistance, params);
        return FrameSearchResponse.from(search.search(query));
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<FrameResponse> create(
            @RequestHeader HttpHeaders headers,
            @Valid @RequestBody CreateFrameRequest request) {
        String actor = currentUser.resolve(headers);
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

    @GetMapping("/{frameId}/history")
    FrameHistoryResponse history(
            @PathVariable @Positive long frameId,
            @RequestParam(name = "source", required = false)
            @Pattern(regexp = "UI|CSV_IMPORT", message = "The source must be UI or CSV_IMPORT.") String source,
            @RequestParam(name = "limit", required = false)
            @Min(1) @Max(FrameHistoryQuery.MAX_LIMIT) Integer limit,
            @RequestParam MultiValueMap<String, String> params) {
        var query = FrameHistoryQuery.parse(frameId, source, limit, params);
        return FrameHistoryResponse.from(frames.history(frameId, query.source(), query.before(), query.limit()));
    }

    @PutMapping(path = "/{frameId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    FrameResponse replace(
            @PathVariable @Positive long frameId,
            @RequestHeader HttpHeaders headers,
            @Valid @RequestBody ReplaceFrameRequest request) {
        String actor = currentUser.resolve(headers);
        var acceptedVersions = FrameEntityTags.acceptedVersions(frameId, headers.getOrEmpty(HttpHeaders.IF_MATCH));
        Frame frame = frames.replace(frameId, acceptedVersions, request.toCommand(), actor);
        return FrameResponse.from(frame);
    }

}
