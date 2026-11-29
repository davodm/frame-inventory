package com.global.ct.frameinventory.frame.search;

import static org.assertj.core.api.Assertions.assertThat;

import com.global.ct.frameinventory.MariaDbIntegrationTest;
import com.global.ct.frameinventory.frame.Frame;
import com.global.ct.frameinventory.frame.FrameChangeDraft;
import com.global.ct.frameinventory.frame.FrameChangeSource;
import com.global.ct.frameinventory.frame.FrameChangeType;
import com.global.ct.frameinventory.frame.FrameCommercial;
import com.global.ct.frameinventory.frame.FrameFormat;
import com.global.ct.frameinventory.frame.FrameLocation;
import com.global.ct.frameinventory.frame.FrameStatus;
import com.global.ct.frameinventory.frame.FrameStore;
import com.global.ct.frameinventory.frame.FrameWrite;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@Import(OpenSearchTestConfiguration.class)
class FrameSearchSyncStoreIntegrationTest extends MariaDbIntegrationTest {

    @Autowired private FrameStore frames;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate transaction;
    @Autowired private OpenSearchFrameIndex index;
    @Autowired private OpenSearchClient client;
    @Autowired private FrameOutboxIndexer indexer;
    @Autowired private FrameIndexRebuilder rebuild;
    @Autowired private MeterRegistry metrics;

    @Test
    void rollbackRemovesTheFrameHistoryAndOutboxEntryTogether() {
        long frameId = 18001;
        transaction.executeWithoutResult(status -> {
            frames.save(write(frame(frameId, "Withdrawn", 0, Set.of())));
            assertThat(outboxVersions(frameId)).containsExactly(0L);
            status.setRollbackOnly();
        });

        assertThat(frames.findByFrameId(frameId)).isEmpty();
        assertThat(frames.findHistory(frameId)).isEmpty();
        assertThat(outboxVersions(frameId)).isEmpty();
    }

    @Test
    void linkPeersGetTheirOwnOutboxVersions() {
        frames.save(write(frame(18002, "Existing", 0, Set.of())));
        frames.save(write(frame(18003, "New", 0, Set.of(18002L))));

        assertThat(outboxVersions(18002)).containsExactly(0L, 1L);
        assertThat(outboxVersions(18003)).containsExactly(0L);
    }

    @Test
    void openSearchRejectsAnActualStaleDocumentAfterTheNewerVersion() throws Exception {
        String target = index.newIndexName();
        index.create(target);
        var newer = FrameSearchDocument.from(frame(18004, "New name", 2, Set.of()));
        var older = FrameSearchDocument.from(frame(18004, "Old name", 1, Set.of()));

        assertThat(index.write(target, List.of(newer))).allMatch(OpenSearchFrameIndex::applied);
        assertThat(index.write(target, List.of(older))).singleElement().satisfies(item -> {
            assertThat(item.status()).isEqualTo(409);
            assertThat(OpenSearchFrameIndex.applied(item)).isTrue();
        });

        var stored = client.get(request -> request.index(target).id("18004"), FrameSearchDocument.class);
        assertThat(stored.source()).isEqualTo(newer);
    }

    @Test
    void eitherBulkVersionConflictOrSuccessAcknowledgesOnlyThatItem() throws Exception {
        String target = index.newIndexName();
        client.indices().create(request -> request.index(target).mappings(mapping -> mapping
                .properties("description", property -> property.long_(number -> number))));
        Frame retried = frames.save(write(frame(18005, "15", 0, Set.of())));
        frames.save(write(frame(18006, "Not a number", 0, Set.of())));
        // A crash before acknowledgment leaves the document indexed and its outbox entry pending.
        // Redelivery of the same external version conflicts safely and allows acknowledgment.
        assertThat(index.write(target, List.of(FrameSearchDocument.from(retried))))
                .allMatch(OpenSearchFrameIndex::applied);
        var permanentFailures = metrics.get("frame.search.outbox.failed").gauge();
        double previousFailures = permanentFailures.value();

        indexer.deliver(target, null);

        assertThat(outboxVersions(18005)).isEmpty();
        assertThat(outboxVersions(18006)).containsExactly(0L);
        assertThat(jdbc.queryForObject("SELECT last_error FROM search_outbox WHERE frame_id = 18006", String.class))
                .isEqualTo("BULK_400");
        assertThat(permanentFailures.value()).isGreaterThan(previousFailures);
        assertThat(client.get(request -> request.index(target).id("18005"), FrameSearchDocument.class).found())
                .isTrue();
    }

    @Test
    void deliveryCatchesAFrameCreatedBehindTheBackfillCursor() throws Exception {
        frames.save(write(frame(18007, "Before the rebuild", 0, Set.of())));
        var build = rebuild.begin();
        rebuild.backfill(build);
        frames.save(write(frame(9001, "Added behind the cursor", 0, Set.of())));
        while (!build.scanComplete) {
            rebuild.backfill(build);
        }

        assertThat(client.get(request -> request.index(build.name).id("9001"), FrameSearchDocument.class).found())
                .isFalse();
        assertThat(indexer.deliver(null, build.name)).isTrue();
        rebuild.verify(build);
        assertThat(client.get(request -> request.index(build.name).id("9001"), FrameSearchDocument.class)
                .source().description()).isEqualTo("Added behind the cursor");
    }

    private List<Long> outboxVersions(long frameId) {
        return jdbc.queryForList("SELECT frame_version FROM search_outbox WHERE frame_id = ? ORDER BY frame_version",
                Long.class, frameId);
    }

    private static FrameWrite write(Frame frame) {
        return new FrameWrite(frame, new FrameChangeDraft(
                FrameChangeType.CREATED, FrameChangeSource.UI, "test", null, List.of()));
    }

    private static Frame frame(long frameId, String description, long version, Set<Long> links) {
        Instant now = Instant.parse("2026-11-29T15:01:00Z");
        return new Frame(frameId, description, FrameStatus.DRAFT, null, now, now, version,
                new FrameLocation(null, null, null, null, null, null, null, null, null, null, null, null),
                new FrameFormat(null, null, null, null, null, null, null, null, null, null),
                new FrameCommercial(null, null, null, null), List.of(), links);
    }
}
