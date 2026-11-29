package com.global.ct.frameinventory.importing;

import java.time.Clock;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class ImportRecovery implements ApplicationRunner {

    private final ImportJobStore jobs;
    private final ImportFileStorage files;
    private final Clock clock;

    ImportRecovery(ImportJobStore jobs, ImportFileStorage files, Clock clock) {
        this.jobs = jobs;
        this.files = files;
        this.clock = clock;
    }

    @Override
    public void run(ApplicationArguments arguments) throws Exception {
        jobs.failInterrupted(clock.instant(), "Import interrupted by application restart.");
        files.deleteStaleFiles();
    }
}
