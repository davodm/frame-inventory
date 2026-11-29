package com.global.ct.frameinventory.frame;

import com.global.ct.frameinventory.frame.search.SearchPort;
import com.global.ct.frameinventory.frame.search.SearchUnavailableException;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Service;

@Service
class FrameSearchService {

    private final SearchPort search;
    private final Counter unavailable;
    private final Timer duration;

    FrameSearchService(SearchPort search, MeterRegistry metrics) {
        this.search = search;
        unavailable = metrics.counter("frame.search.unavailable");
        duration = metrics.timer("frame.search.duration");
    }

    SearchPort.Page search(SearchPort.Criteria query) {
        return duration.record(() -> {
            try {
                return search.search(query);
            } catch (SearchUnavailableException exception) {
                unavailable.increment();
                throw exception;
            }
        });
    }
}
