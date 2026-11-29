package com.global.ct.frameinventory.frame;

import static org.assertj.core.api.Assertions.assertThat;

import com.global.ct.frameinventory.MariaDbIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class FrameIdAllocatorIntegrationTest extends MariaDbIntegrationTest {

    @Autowired
    private FrameIdAllocator frameIdAllocator;

    @Test
    void allocatesUiFrameIdsFromTheReservedRange() {
        long first = frameIdAllocator.nextFrameId();
        long second = frameIdAllocator.nextFrameId();

        assertThat(first).isGreaterThanOrEqualTo(3_000_000_000L);
        assertThat(second).isEqualTo(first + 1);
    }
}
