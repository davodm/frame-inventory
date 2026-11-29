package com.global.ct.frameinventory.importing;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import org.springframework.stereotype.Component;

@Component
class ImportMetrics {

    private static final String ROWS = "frame.import.rows";

    private final Counter created;
    private final Counter updated;
    private final Counter unchanged;
    private final Counter invalid;
    private final Timer duration;

    ImportMetrics(MeterRegistry registry) {
        created = registry.counter(ROWS, "outcome", "created");
        updated = registry.counter(ROWS, "outcome", "updated");
        unchanged = registry.counter(ROWS, "outcome", "unchanged");
        invalid = registry.counter(ROWS, "outcome", "invalid");
        duration = registry.timer("frame.import.duration");
    }

    void recordDuration(Duration elapsed) {
        duration.record(elapsed);
    }

    void recordRows(ImportJob job) {
        created.increment(job.createdRows());
        updated.increment(job.updatedRows());
        unchanged.increment(job.unchangedRows());
        invalid.increment(job.invalidRows());
    }
}
