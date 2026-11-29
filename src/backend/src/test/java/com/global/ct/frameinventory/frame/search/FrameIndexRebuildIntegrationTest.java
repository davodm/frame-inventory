package com.global.ct.frameinventory.frame.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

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
import java.io.IOException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch._types.Refresh;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
@Import(OpenSearchTestConfiguration.class)
class FrameIndexRebuildIntegrationTest extends MariaDbIntegrationTest {

    @Autowired FrameStore frames;
    @Autowired FrameIndexRebuilder rebuild;
    @Autowired SearchPort search;
    @Autowired OpenSearchClient openSearch;
    @Autowired OpenSearchFrameIndex index;
    @Autowired FrameOutboxIndexer indexer;
    @Autowired SearchOutbox outbox;
    @Autowired SearchIndexGenerations generations;
    @Autowired JdbcTemplate jdbc;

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

    @ParameterizedTest
    @CsvSource({
            "10011, frameId, 10010",
            "10012, version, 1",
    })
    void rejectsACandidateWithAnIncorrectFrameIdOrVersion(long frameId, String field, long wrongValue)
            throws Exception {
        save(frameId, "Active station");
        save(frameId + 3, "Sample station");
        rebuildIndex();
        String active = aliasedIndex();

        var candidate = backfillIndex();
        openSearch.update(request -> request.index(candidate.name).id(Long.toString(frameId))
                .doc(Map.of(field, wrongValue)), Map.class);

        assertThatThrownBy(() -> publishVerified(candidate)).isInstanceOf(IOException.class);
        assertThat(aliasedIndex()).isEqualTo(active);
        assertThat(search.search(SearchPort.Criteria.browse(100)).items())
                .anySatisfy(frame -> {
                    assertThat(frame.frameId()).isEqualTo(frameId);
                    assertThat(frame.version()).isZero();
                    assertThat(frame.siteName()).isEqualTo("Active station");
                });
    }

    @ParameterizedTest(name = "alias already moved: {0}")
    @ValueSource(booleans = {false, true})
    void aFreshWorkerRecoversFromPersistedCutoverState(boolean aliasAlreadyMoved) throws Exception {
        long existingFrame = aliasAlreadyMoved ? 10_031L : 10_021L;
        long pendingFrame = existingFrame + 1;
        save(existingFrame, "Frame available before cutover");
        var previous = backfillIndex();
        publishVerified(previous);
        var candidate = backfillIndex();
        rebuild.verify(candidate);
        if (aliasAlreadyMoved) {
            index.publish(candidate.name);
        }
        String activeAtRestart = aliasAlreadyMoved ? candidate.name : previous.name;
        String inactiveAtRestart = aliasAlreadyMoved ? previous.name : candidate.name;
        assertThat(retirementTime(activeAtRestart)).isNull();
        assertThat(retirementTime(inactiveAtRestart)).isNull();

        save(pendingFrame, "Frame committed during cutover");
        // Keep the next build from publishing until the startup state has been observed.
        assertThat(jdbc.update("""
                UPDATE search_outbox SET next_attempt_at = DATE_ADD(UTC_TIMESTAMP(6), INTERVAL 1 HOUR)
                WHERE frame_id = ?
                """, pendingFrame)).isEqualTo(1);

        var worker = new FrameSearchWorker(rebuild, index, generations, indexer, outbox);
        try {
            worker.start();
            try {
                await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
                    assertThat(retirementTime(inactiveAtRestart)).isNotNull();
                    assertThat(index.activeIndex()).isEqualTo(activeAtRestart);
                    assertThat(retirementTime(activeAtRestart)).isNull();
                    assertThat(search.search(SearchPort.Criteria.browse(100)).items())
                            .extracting(SearchPort.Summary::frameId)
                            .contains(existingFrame).doesNotContain(pendingFrame);
                });
            } finally {
                jdbc.update("UPDATE search_outbox SET next_attempt_at = UTC_TIMESTAMP(6) WHERE frame_id = ?",
                        pendingFrame);
            }

            await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
                assertThat(index.activeIndex()).isNotNull().isNotIn(previous.name, candidate.name);
                assertThat(retirementTime(activeAtRestart)).isNotNull();
                assertThat(openSearch.indices().exists(request -> request.index(activeAtRestart)).value()).isTrue();
                assertThat(search.search(SearchPort.Criteria.browse(100)).items())
                        .extracting(SearchPort.Summary::frameId).contains(existingFrame, pendingFrame);
            });
        } finally {
            worker.stop();
        }
    }

    private Timestamp retirementTime(String indexName) {
        return jdbc.queryForObject("SELECT retire_after FROM search_index_generation WHERE index_name = ?",
                Timestamp.class, indexName);
    }

    private List<String> stationNames() {
        return search.search(SearchPort.Criteria.browse(100)).items().stream()
                .filter(frame -> frame.frameId() >= 10001 && frame.frameId() <= 10003)
                .map(SearchPort.Summary::siteName).toList();
    }

    private void rebuildIndex() throws Exception {
        publishVerified(backfillIndex());
    }

    private FrameIndexRebuilder.Build backfillIndex() throws Exception {
        var build = rebuild.begin();
        while (!build.scanComplete) {
            rebuild.backfill(build);
        }
        return build;
    }

    private void publishVerified(FrameIndexRebuilder.Build build) throws Exception {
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
