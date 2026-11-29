package com.global.ct.frameinventory.importing;

import com.global.ct.frameinventory.frame.Frame;
import com.global.ct.frameinventory.frame.FrameStore;
import jakarta.validation.Validator;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class ImportConfiguration {

    private static final int LOOKUP_BATCH_SIZE = 500;

    @Bean
    Clock importClock() {
        return Clock.systemUTC();
    }

    @Bean
    CsvFrameReader csvFrameReader(Validator validator, FrameStore frames) {
        return new CsvFrameReader(
                validator,
                ids -> existingFrameIds(frames, ids),
                frames::findKnownFormatCodes);
    }

    private static Set<Long> existingFrameIds(FrameStore frames, Set<Long> ids) {
        Set<Long> existing = new HashSet<>();
        List<Long> values = new ArrayList<>(ids);
        for (int start = 0; start < values.size(); start += LOOKUP_BATCH_SIZE) {
            int end = Math.min(values.size(), start + LOOKUP_BATCH_SIZE);
            frames.findByFrameIds(values.subList(start, end)).stream()
                    .map(Frame::frameId)
                    .forEach(existing::add);
        }
        return Set.copyOf(existing);
    }
}
