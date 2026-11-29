package com.global.ct.frameinventory.frame;

import static org.assertj.core.api.Assertions.assertThat;

import com.global.ct.frameinventory.MariaDbIntegrationTest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;

@SpringBootTest
@ExtendWith(OutputCaptureExtension.class)
class FrameImportGroupIntegrationTest extends MariaDbIntegrationTest {

    private static final Set<String> FORMAT_CODES = Set.of("D6");

    @Autowired
    private FrameStore frameStore;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void createsAConnectedPairAndTheirHistoryAtomically(CapturedOutput output) {
        long firstId = 2_100_000_001L;
        long secondId = 2_100_000_002L;
        long jobId = importJobId();
        Instant createdAt = Instant.parse("2022-10-01T15:22:50Z");
        Instant modifiedAt = Instant.parse("2026-05-11T21:11:41Z");
        Instant startedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);

        FrameImportResult result = frameStore.importGroup(new FrameImportGroup(
                List.of(
                        candidate(firstId, createdAt, modifiedAt, Set.of(secondId)),
                        candidate(secondId, createdAt, modifiedAt, Set.of(firstId))),
                "CSV operator", jobId, FORMAT_CODES));

        assertThat(result.outcomes()).containsExactlyInAnyOrderEntriesOf(java.util.Map.of(
                firstId, FrameImportOutcome.CREATED,
                secondId, FrameImportOutcome.CREATED));
        Frame first = frameStore.findByFrameId(firstId).orElseThrow();
        Frame second = frameStore.findByFrameId(secondId).orElseThrow();
        assertThat(first.linkedFrameIds()).containsExactly(secondId);
        assertThat(second.linkedFrameIds()).containsExactly(firstId);
        assertThat(first.createdAt()).isEqualTo(createdAt);
        assertThat(first.updatedAt()).isEqualTo(modifiedAt);
        assertThat(first.version()).isZero();
        assertThat(second.version()).isZero();
        assertThat(linkCountFor(firstId)).isEqualTo(1);
        assertThat(frameStore.findHistory(firstId)).singleElement().satisfies(change -> {
            assertThat(change.type()).isEqualTo(FrameChangeType.CREATED);
            assertThat(change.source()).isEqualTo(FrameChangeSource.CSV_IMPORT);
            assertThat(change.actor()).isEqualTo("CSV operator");
            assertThat(change.changedAt()).isAfterOrEqualTo(startedAt);
            assertThat(change.changedAt()).isEqualTo(frameStore.findHistory(secondId).getFirst().changedAt());
            assertThat(change.importJobId()).isEqualTo(jobId);
            assertThat(change.fieldChanges()).contains(
                    new FieldChange("status", "Status", null, "LIVE"),
                    new FieldChange("linkedFrameIds." + secondId, "Linked frame", null, Long.toString(secondId)));
        });
        var events = output.getAll().lines().filter(line -> line.contains("\"message\":\"Frame changed\"")).toList();
        assertThat(events).hasSize(2).allSatisfy(line ->
                assertThat(line).contains("\"linkedFrameIds\"").doesNotContain("linkedFrameIds."));
    }

    @Test
    void updatesCsvManagedStateOnceThenTreatsTheSameStateAsUnchanged() {
        long frameId = 2_100_000_101L;
        Instant originalCreatedAt = Instant.parse("2026-01-01T09:00:00Z");
        FrameImportCandidate imported = candidate(
                frameId,
                Instant.parse("2020-01-01T00:00:00Z"),
                Instant.parse("2020-01-02T00:00:00Z"),
                Set.of());
        Frame initial = new Frame(
                frameId, "Keep this description", FrameStatus.DRAFT, null,
                originalCreatedAt, originalCreatedAt, 0,
                imported.location(), imported.format(), imported.commercial(),
                imported.externalReferences(), Set.of());
        frameStore.save(new FrameWrite(initial, new FrameChangeDraft(
                FrameChangeType.CREATED, FrameChangeSource.UI, "Editor",
                null, List.of(new FieldChange("status", "Status", null, "DRAFT")))));

        FrameImportResult first = frameStore.importGroup(new FrameImportGroup(
                List.of(imported), "CSV operator", importJobId(), FORMAT_CODES));

        Frame updated = frameStore.findByFrameId(frameId).orElseThrow();
        assertThat(first.outcomes()).containsEntry(frameId, FrameImportOutcome.UPDATED);
        assertThat(updated.description()).isEqualTo("Keep this description");
        assertThat(updated.status()).isEqualTo(FrameStatus.LIVE);
        assertThat(updated.createdAt()).isEqualTo(originalCreatedAt);
        assertThat(updated.updatedAt()).isEqualTo(frameStore.findHistory(frameId).getFirst().changedAt());
        assertThat(updated.version()).isEqualTo(1);
        assertThat(frameStore.findHistory(frameId).getFirst().fieldChanges())
                .containsExactly(new FieldChange("status", "Status", "DRAFT", "LIVE"));

        FrameImportResult second = frameStore.importGroup(new FrameImportGroup(
                List.of(imported), "CSV operator", importJobId(), FORMAT_CODES));

        Frame unchanged = frameStore.findByFrameId(frameId).orElseThrow();
        assertThat(second.outcomes()).containsEntry(frameId, FrameImportOutcome.UNCHANGED);
        assertThat(unchanged.version()).isEqualTo(1);
        assertThat(unchanged.updatedAt()).isEqualTo(updated.updatedAt());
        assertThat(frameStore.findHistory(frameId)).hasSize(2);
    }

    @Test
    void removesALinkAndVersionsBothImportedEndpointsOnce() {
        long firstId = 2_100_000_201L;
        long secondId = 2_100_000_202L;
        Instant createdAt = Instant.parse("2022-10-01T15:22:50Z");
        Instant modifiedAt = Instant.parse("2026-05-11T21:11:41Z");
        frameStore.importGroup(new FrameImportGroup(
                List.of(
                        candidate(firstId, createdAt, modifiedAt, Set.of(secondId)),
                        candidate(secondId, createdAt, modifiedAt, Set.of(firstId))),
                "CSV operator", importJobId(), FORMAT_CODES));

        FrameImportResult result = frameStore.importGroup(new FrameImportGroup(
                List.of(
                        candidate(firstId, createdAt, modifiedAt, Set.of()),
                        candidate(secondId, createdAt, modifiedAt, Set.of())),
                "CSV operator", importJobId(), FORMAT_CODES));

        assertThat(result.outcomes()).containsOnly(
                java.util.Map.entry(firstId, FrameImportOutcome.UPDATED),
                java.util.Map.entry(secondId, FrameImportOutcome.UPDATED));
        assertThat(frameStore.findByFrameId(firstId).orElseThrow()).satisfies(frame -> {
            assertThat(frame.version()).isEqualTo(1);
            assertThat(frame.linkedFrameIds()).isEmpty();
        });
        assertThat(frameStore.findByFrameId(secondId).orElseThrow()).satisfies(frame -> {
            assertThat(frame.version()).isEqualTo(1);
            assertThat(frame.linkedFrameIds()).isEmpty();
        });
        assertThat(frameStore.findHistory(firstId).getFirst().fieldChanges())
                .containsExactly(new FieldChange(
                        "linkedFrameIds." + secondId, "Linked frame", Long.toString(secondId), null));
        assertThat(linkCountFor(firstId)).isZero();
    }

    @Test
    void rollsBackTheWholeGroupWhenHistoryCannotReferenceTheImportJob() {
        long firstId = 2_100_000_301L;
        long secondId = 2_100_000_302L;
        Instant sourceTime = Instant.parse("2026-05-11T21:11:41Z");

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> frameStore.importGroup(new FrameImportGroup(
                List.of(
                        candidate(firstId, sourceTime, sourceTime, Set.of(secondId)),
                        candidate(secondId, sourceTime, sourceTime, Set.of(firstId))),
                "CSV operator", Long.MAX_VALUE, FORMAT_CODES)))
                .isInstanceOf(RuntimeException.class);

        assertThat(frameStore.findByFrameId(firstId)).isEmpty();
        assertThat(frameStore.findByFrameId(secondId)).isEmpty();
    }

    private FrameImportCandidate candidate(
            long frameId, Instant createdAt, Instant modifiedAt, Set<Long> links) {
        return new FrameImportCandidate(
                frameId,
                createdAt,
                modifiedAt,
                FrameStatus.LIVE,
                null,
                new FrameLocation("0159", 4115L, "Acton", "Address", "London", "UK", "Acton",
                        "W3 0SL", new GeoPoint(51.5269, -0.2837), FrameEnvironment.ROADSIDE, 493, "01"),
                new FrameFormat("D6", null, DisplayType.DIGITAL, (byte) 2, (short) 6,
                        "DM6", "D6LT", 720, 480, SizeClass.LARGE),
                new FrameCommercial(null, null, null, false),
                List.of(new FrameExternalReference(
                        ExternalSystem.BROADSIGN, ExternalReferenceType.DOMAIN, "5123637")),
                links);
    }

    private int linkCountFor(long frameId) {
        return jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM frame_link link
                JOIN frame ON frame.id IN (link.lower_frame_pk, link.upper_frame_pk)
                WHERE frame.frame_id = ?
                """, Integer.class, frameId);
    }

    private long importJobId() {
        GeneratedKeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement("""
                    INSERT INTO import_job (
                        file_name, actor, status, requested_at, total_rows,
                        created_rows, updated_rows, unchanged_rows, invalid_rows, warning_count,
                        issues, issues_truncated, version
                    ) VALUES (
                        'frames.csv', 'CSV operator', 'RUNNING', CURRENT_TIMESTAMP(6), 0,
                        0, 0, 0, 0, 0, JSON_ARRAY(), FALSE, 0
                    )
                    """, new String[] {"id"});
            return statement;
        }, keys);
        return keys.getKey().longValue();
    }
}
