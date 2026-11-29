package com.global.ct.frameinventory.importing;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
class ImportSubmissionService {

    private static final Logger LOGGER = LoggerFactory.getLogger(ImportSubmissionService.class);

    private final ImportJobStore jobs;
    private final CsvFrameReader reader;
    private final ImportFileStorage files;
    private final ImportTaskQueue queue;
    private final ImportJobRunner runner;
    private final Clock clock;

    ImportSubmissionService(
            ImportJobStore jobs,
            CsvFrameReader reader,
            ImportFileStorage files,
            ImportTaskQueue queue,
            ImportJobRunner runner,
            Clock clock) {
        this.jobs = jobs;
        this.reader = reader;
        this.files = files;
        this.queue = queue;
        this.runner = runner;
        this.clock = clock;
    }

    ImportJob submit(MultipartFile upload, String actor) throws IOException {
        if (upload.getSize() > ImportFileStorage.MAX_FILE_BYTES) {
            throw new ImportFileTooLargeException();
        }
        String fileName = ImportFileStorage.safeFileName(upload.getOriginalFilename());
        try (InputStream source = upload.getInputStream()) {
            reader.validateUpload(source);
        }
        Path staged = files.stage(upload);
        boolean reserved = false;
        boolean submitted = false;
        ImportJob job = null;
        try {
            reserved = queue.tryReserve();
            if (!reserved) {
                throw new ImportQueueFullException();
            }
            job = jobs.createPending(fileName, actor, clock.instant());
            long jobId = job.id();
            reserved = false;
            queue.submitReserved(jobId, () -> runner.run(jobId, staged));
            submitted = true;
            return job;
        } catch (RuntimeException exception) {
            if (job != null && !submitted) {
                failUnsubmittedJob(job.id());
            }
            throw exception;
        } finally {
            if (!submitted) {
                if (reserved) {
                    queue.release();
                }
                files.delete(staged);
            }
        }
    }

    private void failUnsubmittedJob(long jobId) {
        try {
            jobs.failIfUnfinished(jobId, clock.instant(), "Import could not be queued for processing.");
        } catch (RuntimeException exception) {
            LOGGER.error("Import Job {} could not be moved out of PENDING after queue failure: {}",
                    jobId, exception.getClass().getName());
        }
    }
}
