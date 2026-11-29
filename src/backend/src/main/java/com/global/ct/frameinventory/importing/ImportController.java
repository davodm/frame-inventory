package com.global.ct.frameinventory.importing;

import com.global.ct.frameinventory.common.CurrentUser;
import jakarta.validation.constraints.Positive;
import java.io.IOException;
import java.net.URI;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping(path = "/api/imports", produces = MediaType.APPLICATION_JSON_VALUE)
class ImportController {

    private final ImportSubmissionService submissions;
    private final ImportJobStore jobs;
    private final CurrentUser currentUser;

    ImportController(ImportSubmissionService submissions, ImportJobStore jobs, CurrentUser currentUser) {
        this.submissions = submissions;
        this.jobs = jobs;
        this.currentUser = currentUser;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<ImportResponse> submit(
            @RequestHeader HttpHeaders headers,
            @RequestPart("file") MultipartFile file) throws IOException {
        ImportJob job = submissions.submit(file, currentUser.resolve(headers));
        URI location = URI.create("/api/imports/" + job.id());
        return ResponseEntity.accepted().location(location).body(ImportResponse.from(job));
    }

    @GetMapping("/{jobId}")
    ImportResponse get(@PathVariable @Positive long jobId) {
        return jobs.find(jobId)
                .map(ImportResponse::from)
                .orElseThrow(() -> new ImportJobNotFoundException(jobId));
    }
}
