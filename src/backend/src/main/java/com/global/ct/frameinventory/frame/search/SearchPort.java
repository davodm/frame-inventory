package com.global.ct.frameinventory.frame.search;

import com.global.ct.frameinventory.frame.DisplayType;
import com.global.ct.frameinventory.frame.FrameEnvironment;
import com.global.ct.frameinventory.frame.FrameStatus;
import java.time.Instant;
import java.util.List;

public interface SearchPort {

    List<Summary> browse(int limit);

    record Summary(long frameId, String description, FrameStatus status, String siteName,
                   String address, String town, String region, String postcode,
                   FrameEnvironment environment, DisplayType type, String formatCode,
                   Integer distanceToClosestSchool, Instant updatedAt, long version) {
    }
}
