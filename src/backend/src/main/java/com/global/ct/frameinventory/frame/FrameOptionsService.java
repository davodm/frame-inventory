package com.global.ct.frameinventory.frame;

import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
class FrameOptionsService {

    private final FrameStore store;

    FrameOptionsService(FrameStore store) {
        this.store = store;
    }

    FrameOptions getOptions() {
        FrameStore.OptionValues values = store.findOptionValues();
        List<String> regions = values.locations().stream()
                .map(FrameStore.ObservedLocation::region)
                .filter(StringUtils::hasText)
                .distinct()
                .sorted()
                .toList();
        List<FrameOptions.Town> towns = values.locations().stream()
                .filter(location -> StringUtils.hasText(location.town()))
                .map(location -> new FrameOptions.Town(
                        StringUtils.hasText(location.region()) ? location.region() : null, location.town()))
                .distinct()
                .sorted(Comparator.comparing(FrameOptions.Town::region,
                                Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(FrameOptions.Town::town))
                .toList();
        return new FrameOptions(regions, towns, values.formats());
    }
}
