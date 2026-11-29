package com.global.ct.frameinventory.importing;

import com.global.ct.frameinventory.frame.FrameStore;
import jakarta.validation.Validator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class ImportConfiguration {

    private static final int LOOKUP_BATCH_SIZE = 500;

    @Bean
    CsvFrameReader csvFrameReader(Validator validator, FrameStore frames) {
        return new CsvFrameReader(
                validator,
                ids -> existingLinks(frames, ids));
    }

    private static Map<Long, Set<Long>> existingLinks(FrameStore frames, Set<Long> ids) {
        Map<Long, Set<Long>> links = new HashMap<>();
        List<Long> values = new ArrayList<>(ids);
        for (int start = 0; start < values.size(); start += LOOKUP_BATCH_SIZE) {
            int end = Math.min(values.size(), start + LOOKUP_BATCH_SIZE);
            frames.findByFrameIds(values.subList(start, end))
                    .forEach(frame -> links.put(frame.frameId(), frame.linkedFrameIds()));
        }
        return Map.copyOf(links);
    }
}
