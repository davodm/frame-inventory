package com.global.ct.frameinventory.frame.search;

import static org.assertj.core.api.Assertions.assertThat;

import com.global.ct.frameinventory.MariaDbIntegrationTest;
import com.global.ct.frameinventory.frame.Frame;
import com.global.ct.frameinventory.frame.FrameChangeDraft;
import com.global.ct.frameinventory.frame.FrameChangeSource;
import com.global.ct.frameinventory.frame.FrameChangeType;
import com.global.ct.frameinventory.frame.FrameCommercial;
import com.global.ct.frameinventory.frame.FrameEnvironment;
import com.global.ct.frameinventory.frame.FrameFormat;
import com.global.ct.frameinventory.frame.FrameLocation;
import com.global.ct.frameinventory.frame.FrameStatus;
import com.global.ct.frameinventory.frame.FrameStore;
import com.global.ct.frameinventory.frame.FrameWrite;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch._types.Refresh;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest
@Import(OpenSearchTestConfiguration.class)
class FrameIndexRebuildIntegrationTest extends MariaDbIntegrationTest {

    @Autowired FrameStore frames;
    @Autowired FrameIndexRebuilder rebuild;
    @Autowired SearchPort search;
    @Autowired OpenSearchClient openSearch;
    @Autowired OpenSearchFrameIndex index;

    @Test
    void publishesVerifiedRebuildsThroughTheAlias() throws Exception {
        save(10001, "Waterloo");
        save(10002, "Paddington");

        rebuildIndex();

        String first = aliasedIndex();
        assertThat(stationNames()).containsExactly("Waterloo", "Paddington");

        openSearch.update(request -> request.index(first).id("10001").doc(Map.of("siteName", "Drifted"))
                .refresh(Refresh.True), Map.class);
        assertThat(stationNames()).containsExactly("Drifted", "Paddington");

        save(10003, "Victoria");
        rebuildIndex();

        assertThat(aliasedIndex()).isNotEqualTo(first);
        assertThat(openSearch.indices().exists(request -> request.index(first)).value()).isTrue();
        assertThat(stationNames()).containsExactly("Waterloo", "Paddington", "Victoria");
    }

    private List<String> stationNames() {
        return search.search(SearchPort.Criteria.browse(100)).items().stream()
                .filter(frame -> frame.frameId() >= 10001 && frame.frameId() <= 10003)
                .map(SearchPort.Summary::siteName).toList();
    }

    private void rebuildIndex() throws Exception {
        var build = rebuild.begin();
        while (!build.scanComplete) {
            rebuild.backfill(build);
        }
        rebuild.verify(build);
        index.publish(build.name);
    }

    private String aliasedIndex() throws Exception {
        var indices = openSearch.indices().getAlias(request -> request.name("frames-search")).result().keySet();
        assertThat(indices).hasSize(1);
        return indices.iterator().next();
    }

    private void save(long id, String name) {
        Instant timestamp = Instant.parse("2026-11-29T10:00:00.123456Z");
        var frame = new Frame(id, null, FrameStatus.DRAFT, null, timestamp, timestamp, 0,
                new FrameLocation(null, null, name, null, "London", null, null, null, null,
                        FrameEnvironment.RAIL, null, null),
                new FrameFormat(null, null, null, null, null, null, null, null, null, null),
                new FrameCommercial(null, null, null, null), List.of(), Set.of());
        frames.save(new FrameWrite(frame, new FrameChangeDraft(
                FrameChangeType.CREATED, FrameChangeSource.UI, "test", null, List.of())));
    }
}
