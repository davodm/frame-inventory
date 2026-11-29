package com.global.ct.frameinventory.frame.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.opensearch.client.opensearch._types.FieldValue;

class FrameSearchCursorTest {

    private final FrameSearchCursor cursors = new FrameSearchCursor(new ObjectMapper());

    @Test
    void expiresAtTheSnapshotDeadlineAndKeepsNumericSortValuesExact() {
        var originalSort = List.of(FieldValue.of(0.125), FieldValue.of(9_007_199_254_740_993L));
        String cursor = cursors.encode("scope", "snapshot", 120_000, originalSort);

        var position = cursors.decode(cursor, "scope", 119_999);

        assertThat(position.sort().getFirst().doubleValue()).isEqualTo(0.125);
        assertThat(position.sort().getLast().longValue()).isEqualTo(9_007_199_254_740_993L);
        assertThatThrownBy(() -> cursors.decode(cursor, "scope", 120_000))
                .isInstanceOf(InvalidSearchParameter.class);
    }
}
