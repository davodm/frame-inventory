package com.global.ct.frameinventory.importing;

import com.global.ct.frameinventory.frame.FrameImportCandidate;
import com.global.ct.frameinventory.frame.FrameImportGroup;
import com.global.ct.frameinventory.frame.FrameImportResult;
import com.global.ct.frameinventory.frame.FrameStore;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class ImportGroupTransaction {

    private final FrameStore frames;
    private final ImportJobStore jobs;

    ImportGroupTransaction(FrameStore frames, ImportJobStore jobs) {
        this.frames = frames;
        this.jobs = jobs;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public FrameImportResult apply(
            long jobId,
            String actor,
            List<FrameImportCandidate> candidates,
            Set<String> formatCodes) {
        FrameImportResult result = frames.importGroup(
                new FrameImportGroup(candidates, actor, jobId, formatCodes));
        jobs.recordOutcomes(jobId, result);
        return result;
    }
}
