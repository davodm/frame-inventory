package com.global.ct.frameinventory.frame;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.global.ct.frameinventory.MariaDbIntegrationTest;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
class FrameStoreIntegrationTest extends MariaDbIntegrationTest {

    @Autowired
    private FrameStore frameStore;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void readsStoredHistoryWithExtraProperties() {
        long frameId = 1_300_100_001L;
        Instant changedAt = Instant.parse("2026-11-29T11:00:00Z");
        frameStore.save(new FrameWrite(draftFrame(frameId, null, changedAt, 0), createdChange(changedAt)));
        jdbc.update("""
                UPDATE frame_change SET field_changes = ?
                WHERE frame_pk = (SELECT id FROM frame WHERE frame_id = ?)
                """, """
                [{"field":"description","before":null,"after":"Initial description","displayHint":"text"}]
                """, frameId);

        assertThat(frameStore.findHistory(frameId)).singleElement().satisfies(change ->
                assertThat(change.fieldChanges()).containsExactly(
                        new FieldChange("description", "Description", null, "Initial description")));
    }

    @Test
    void savesAndReloadsACompleteFrameWithItsCreationHistory() {
        Instant createdAt = Instant.parse("2022-10-01T15:23:26Z");
        Instant updatedAt = Instant.parse("2026-05-12T04:00:30Z");
        Frame frame = new Frame(
                1_234_604_983L,
                "Digital panel above the ticket hall",
                FrameStatus.LIVE,
                null,
                createdAt,
                updatedAt,
                0,
                new FrameLocation(
                        "0159",
                        1442L,
                        "Oxford Circus",
                        "TICKET HALL",
                        "London",
                        "UK",
                        "London West End",
                        "W1D 2LR",
                        new GeoPoint(51.5152, -0.1419),
                        FrameEnvironment.UNDERGROUND,
                        190,
                        "01"),
                new FrameFormat(
                        "6_SHEET",
                        null,
                        DisplayType.DIGITAL,
                        (byte) 2,
                        (short) 6,
                        "D06",
                        "D6LT",
                        1920,
                        1080,
                        SizeClass.SMALL),
                new FrameCommercial(
                        new BigDecimal("0.2171"),
                        new BigDecimal("125.50"),
                        PricingGrade.CORE,
                        true),
                List.of(
                        new FrameExternalReference(
                                ExternalSystem.PRICING,
                                ExternalReferenceType.PRICE_ENTITY,
                                "RSINL"),
                        new FrameExternalReference(
                                ExternalSystem.BROADSIGN,
                                ExternalReferenceType.DISPLAY_UNIT,
                                "372560500")),
                Set.of());
        FrameChangeDraft change = new FrameChangeDraft(
                FrameChangeType.CREATED,
                FrameChangeSource.CSV_IMPORT,
                "System",
                Instant.parse("2026-11-29T09:00:00Z"),
                null,
                List.of(new FieldChange("frame", "frame", null, "created")));

        Frame saved = frameStore.save(new FrameWrite(frame, change));
        Frame reloaded = frameStore.findByFrameId(1_234_604_983L).orElseThrow();
        List<FrameChange> history = frameStore.findHistory(1_234_604_983L);

        assertThat(saved.version()).isZero();
        assertThat(reloaded.description()).isEqualTo("Digital panel above the ticket hall");
        assertThat(reloaded.location().coordinates()).isEqualTo(new GeoPoint(51.5152, -0.1419));
        assertThat(reloaded.format().sizeGroupCode()).isEqualTo("006");
        assertThat(reloaded.commercial().productionRateCard())
                .isEqualByComparingTo("125.50");
        assertThat(reloaded.externalReferences()).hasSize(2);
        assertThat(reloaded.createdAt()).isEqualTo(createdAt);
        assertThat(reloaded.updatedAt()).isEqualTo(updatedAt);
        assertThat(history).singleElement().satisfies(event -> {
            assertThat(event.frameVersion()).isZero();
            assertThat(event.type()).isEqualTo(FrameChangeType.CREATED);
            assertThat(event.fieldChanges())
                    .containsExactly(new FieldChange("frame", "frame", null, "created"));
        });
    }

    @Test
    void locationOnlyEditAdvancesTheRootVersionAndAppendsHistory() {
        long frameId = 3_000_000_101L;
        Frame created = frameStore.save(new FrameWrite(
                draftFrame(frameId, null, Instant.parse("2026-11-29T10:00:00Z"), 0),
                createdChange(Instant.parse("2026-11-29T10:00:00Z"))));
        FrameLocation movedLocation = new FrameLocation(
                null,
                null,
                null,
                null,
                "London",
                "UK",
                "London",
                "SE1 8SW",
                new GeoPoint(51.5036, -0.1143),
                null,
                null,
                null);
        Frame edited = draftFrame(
                frameId,
                movedLocation,
                Instant.parse("2026-11-29T10:05:00Z"),
                created.version());
        FrameChangeDraft editChange = new FrameChangeDraft(
                FrameChangeType.UPDATED,
                FrameChangeSource.UI,
                "Maya Patel",
                Instant.parse("2026-11-29T10:05:00Z"),
                null,
                List.of(new FieldChange("location.postcode", "Postcode", null, "SE1 8SW")));

        Frame saved = frameStore.save(new FrameWrite(edited, editChange));
        List<FrameChange> history = frameStore.findHistory(frameId);

        assertThat(saved.version()).isEqualTo(1);
        assertThat(saved.location()).isEqualTo(movedLocation);
        assertThat(history).extracting(FrameChange::frameVersion).containsExactly(1L, 0L);
        assertThat(history.getFirst().fieldChanges())
                .containsExactly(new FieldChange("location.postcode", "Postcode", null, "SE1 8SW"));
    }

    @Test
    void linkedFramesAreStoredOnceAndReadSymmetrically() {
        long firstFrameId = 3_000_000_201L;
        long secondFrameId = 3_000_000_202L;
        frameStore.save(new FrameWrite(
                draftFrame(firstFrameId, null, Instant.parse("2026-11-29T11:00:00Z"), 0),
                createdChange(Instant.parse("2026-11-29T11:00:00Z"))));
        Frame secondFrame = withLinks(
                draftFrame(secondFrameId, null, Instant.parse("2026-11-29T11:01:00Z"), 0),
                Set.of(firstFrameId));

        frameStore.save(new FrameWrite(
                secondFrame,
                createdChange(Instant.parse("2026-11-29T11:01:00Z"))));

        assertThat(frameStore.findByFrameId(firstFrameId).orElseThrow().linkedFrameIds())
                .containsExactly(secondFrameId);
        assertThat(frameStore.findByFrameId(secondFrameId).orElseThrow().linkedFrameIds())
                .containsExactly(firstFrameId);
        assertThat(frameStore.findByFrameId(firstFrameId).orElseThrow().version()).isEqualTo(1);
        assertThat(frameStore.findHistory(firstFrameId).getFirst().fieldChanges())
                .containsExactly(linkChange(secondFrameId, true));
        assertThat(frameStore.findHistory(secondFrameId)).singleElement().satisfies(change -> {
            assertThat(change.type()).isEqualTo(FrameChangeType.CREATED);
            assertThat(change.frameVersion()).isZero();
            assertThat(change.fieldChanges()).contains(linkChange(firstFrameId, true));
        });

        long unaffectedId = 3_000_000_203L;
        Instant peerCreatedAt = Instant.parse("2026-11-29T11:02:00Z");
        frameStore.save(new FrameWrite(
                withLinks(draftFrame(unaffectedId, null, peerCreatedAt, 0), Set.of(secondFrameId)),
                createdChange(peerCreatedAt)));
        long addedPeerId = 3_000_000_204L;
        frameStore.save(new FrameWrite(
                draftFrame(addedPeerId, null, peerCreatedAt, 0), createdChange(peerCreatedAt)));

        Frame beforeRemoval = frameStore.findByFrameId(secondFrameId).orElseThrow();
        Instant removedAt = Instant.parse("2026-11-29T11:03:00Z");
        Frame afterRemoval = frameStore.save(new FrameWrite(
                withLinks(beforeRemoval, Set.of(unaffectedId, addedPeerId)),
                new FrameChangeDraft(FrameChangeType.UPDATED, FrameChangeSource.CSV_IMPORT,
                        "link-importer", removedAt, null, List.of())));

        assertThat(afterRemoval.version()).isEqualTo(beforeRemoval.version() + 1);
        assertThat(afterRemoval.updatedAt()).isAfter(beforeRemoval.updatedAt());
        assertThat(afterRemoval.linkedFrameIds()).containsExactlyInAnyOrder(unaffectedId, addedPeerId);
        assertThat(frameStore.findHistory(secondFrameId).getFirst().fieldChanges())
                .containsExactly(linkChange(firstFrameId, false), linkChange(addedPeerId, true));
        assertThat(frameStore.findByFrameId(firstFrameId).orElseThrow().linkedFrameIds()).isEmpty();
        assertThat(frameStore.findByFrameId(firstFrameId).orElseThrow().version()).isEqualTo(2);
        assertThat(frameStore.findHistory(firstFrameId).getFirst()).satisfies(change -> {
            assertThat(change.type()).isEqualTo(FrameChangeType.UPDATED);
            assertThat(change.frameVersion()).isEqualTo(2);
            assertThat(change.source()).isEqualTo(FrameChangeSource.CSV_IMPORT);
            assertThat(change.actor()).isEqualTo("link-importer");
            assertThat(change.changedAt()).isEqualTo(removedAt);
            assertThat(change.fieldChanges()).containsExactly(linkChange(secondFrameId, false));
        });
        assertThat(frameStore.findByFrameId(unaffectedId).orElseThrow().version()).isZero();
        assertThat(frameStore.findHistory(unaffectedId)).hasSize(1);
        assertThat(frameStore.findByFrameId(addedPeerId).orElseThrow().version()).isEqualTo(1);
        assertThat(frameStore.findHistory(addedPeerId).getFirst().fieldChanges())
                .containsExactly(linkChange(secondFrameId, true));
    }

    @Test
    void editsAnExternalReferenceWithoutRecreatingItsIdentity() {
        long frameId = 3_000_000_301L;
        Frame initial = withExternalReferences(
                draftFrame(frameId, null, Instant.parse("2026-11-29T12:00:00Z"), 0),
                List.of(new FrameExternalReference(
                        ExternalSystem.BROADSIGN,
                        ExternalReferenceType.DISPLAY_UNIT,
                        "old-value")));
        Frame created = frameStore.save(new FrameWrite(
                initial,
                createdChange(Instant.parse("2026-11-29T12:00:00Z"))));
        Frame edited = withExternalReferences(
                draftFrame(
                        frameId,
                        null,
                        Instant.parse("2026-11-29T12:05:00Z"),
                        created.version()),
                List.of(new FrameExternalReference(
                        ExternalSystem.BROADSIGN,
                        ExternalReferenceType.DISPLAY_UNIT,
                        "new-value")));
        FrameChangeDraft change = new FrameChangeDraft(
                FrameChangeType.UPDATED,
                FrameChangeSource.UI,
                "Maya Patel",
                Instant.parse("2026-11-29T12:05:00Z"),
                null,
                List.of(new FieldChange(
                        "externalReferences.BROADSIGN.DISPLAY_UNIT",
                        "Broadsign display unit ID",
                        "old-value",
                        "new-value")));

        Frame saved = frameStore.save(new FrameWrite(edited, change));

        assertThat(saved.externalReferences())
                .containsExactly(new FrameExternalReference(
                        ExternalSystem.BROADSIGN,
                        ExternalReferenceType.DISPLAY_UNIT,
                        "new-value"));
        assertThat(saved.version()).isEqualTo(1);
    }

    @Test
    void rejectsAStaleEditWithoutAppendingHistory() {
        long frameId = 3_000_000_401L;
        Frame original = frameStore.save(new FrameWrite(
                draftFrame(frameId, null, Instant.parse("2026-11-29T13:00:00Z"), 0),
                createdChange(Instant.parse("2026-11-29T13:00:00Z"))));
        Frame firstEdit = draftFrame(
                frameId,
                null,
                Instant.parse("2026-11-29T13:01:00Z"),
                original.version());
        FrameChangeDraft update = new FrameChangeDraft(
                FrameChangeType.UPDATED,
                FrameChangeSource.UI,
                "Maya Patel",
                Instant.parse("2026-11-29T13:01:00Z"),
                null,
                List.of(new FieldChange("description", "Description", null, "first edit")));
        frameStore.save(new FrameWrite(firstEdit, update));
        Frame stale = draftFrame(
                frameId,
                null,
                Instant.parse("2026-11-29T13:02:00Z"),
                original.version());

        assertThatThrownBy(() -> frameStore.save(new FrameWrite(stale, update)))
                .isInstanceOf(FrameVersionConflictException.class);
        assertThat(frameStore.findByFrameId(frameId).orElseThrow().version()).isEqualTo(1);
        assertThat(frameStore.findHistory(frameId)).hasSize(2);
    }

    @Test
    void rollsBackTheFrameWhenItsHistoryCannotBeWritten() {
        long frameId = 3_000_000_402L;
        long peerId = 3_000_000_403L;
        Instant changedAt = Instant.parse("2026-11-29T13:10:00Z");
        frameStore.save(new FrameWrite(draftFrame(peerId, null, changedAt, 0), createdChange(changedAt)));
        Frame frame = withLinks(draftFrame(frameId, null, changedAt, 0), Set.of(peerId));
        FrameChangeDraft changeWithUnknownImportJob = new FrameChangeDraft(
                FrameChangeType.CREATED,
                FrameChangeSource.CSV_IMPORT,
                "System",
                Instant.parse("2026-11-29T13:10:00Z"),
                Long.MAX_VALUE,
                List.of(new FieldChange("frame", "frame", null, "created")));

        assertThatThrownBy(() -> frameStore.save(
                new FrameWrite(frame, changeWithUnknownImportJob)))
                .isInstanceOf(RuntimeException.class);
        assertThat(frameStore.findByFrameId(frameId)).isEmpty();
        assertThat(frameStore.findByFrameId(peerId).orElseThrow()).satisfies(peer -> {
            assertThat(peer.version()).isZero();
            assertThat(peer.linkedFrameIds()).isEmpty();
        });
        assertThat(frameStore.findHistory(peerId)).hasSize(1);
    }

    @Test
    void returnsBoundedBatchesInBusinessIdOrder() {
        List<Long> frameIds = List.of(
                3_000_000_503L,
                3_000_000_501L,
                3_000_000_502L);
        for (long frameId : frameIds) {
            Instant changedAt = Instant.parse("2026-11-29T14:00:00Z");
            frameStore.save(new FrameWrite(
                    draftFrame(frameId, null, changedAt, 0),
                    createdChange(changedAt)));
        }

        List<Frame> batch = frameStore.findBatchAfter(3_000_000_501L, 2);

        assertThat(batch).extracting(Frame::frameId)
                .containsExactly(3_000_000_502L, 3_000_000_503L);
    }

    @Test
    void allowsTheSameExternalValueOnDifferentFrames() {
        FrameExternalReference sharedReference = new FrameExternalReference(
                ExternalSystem.BROADSIGN,
                ExternalReferenceType.DOMAIN,
                "5123640");
        long firstFrameId = 3_000_000_601L;
        long secondFrameId = 3_000_000_602L;
        Instant changedAt = Instant.parse("2026-11-29T14:30:00Z");

        frameStore.save(new FrameWrite(
                withExternalReferences(
                        draftFrame(firstFrameId, null, changedAt, 0),
                        List.of(sharedReference)),
                createdChange(changedAt)));
        frameStore.save(new FrameWrite(
                withExternalReferences(
                        draftFrame(secondFrameId, null, changedAt, 0),
                        List.of(sharedReference)),
                createdChange(changedAt)));

        assertThat(frameStore.findByFrameIds(List.of(firstFrameId, secondFrameId)))
                .allSatisfy(frame -> assertThat(frame.externalReferences())
                        .containsExactly(sharedReference));
    }

    @Test
    void preservesTheOriginalCreationTimestampOnEdit() {
        long frameId = 3_000_000_701L;
        Instant originalCreatedAt = Instant.parse("2026-11-29T15:00:00Z");
        Frame initial = withCreatedAt(
                draftFrame(frameId, null, originalCreatedAt, 0),
                originalCreatedAt);
        Frame created = frameStore.save(new FrameWrite(
                initial,
                createdChange(originalCreatedAt)));
        Frame edited = withCreatedAt(
                draftFrame(
                        frameId,
                        null,
                        Instant.parse("2026-11-29T15:05:00Z"),
                        created.version()),
                Instant.parse("2020-01-01T00:00:00Z"));
        FrameChangeDraft update = new FrameChangeDraft(
                FrameChangeType.UPDATED,
                FrameChangeSource.UI,
                "Maya Patel",
                Instant.parse("2026-11-29T15:05:00Z"),
                null,
                List.of(new FieldChange("description", "Description", null, "edited")));

        Frame saved = frameStore.save(new FrameWrite(edited, update));

        assertThat(saved.createdAt()).isEqualTo(originalCreatedAt);
        assertThat(frameStore.findByFrameId(frameId).orElseThrow().createdAt())
                .isEqualTo(originalCreatedAt);
    }

    private static Frame draftFrame(
            long frameId,
            FrameLocation location,
            Instant updatedAt,
            long version) {
        return new Frame(
                frameId,
                null,
                FrameStatus.DRAFT,
                null,
                Instant.parse("2026-11-29T10:00:00Z"),
                updatedAt,
                version,
                location == null
                        ? new FrameLocation(
                                null, null, null, null, null, null,
                                null, null, null, null, null, null)
                        : location,
                new FrameFormat(
                        null, null, null, null, null,
                        null, null, null, null, null),
                new FrameCommercial(null, null, null, null),
                List.of(),
                Set.of());
    }

    private static FrameChangeDraft createdChange(Instant changedAt) {
        return new FrameChangeDraft(
                FrameChangeType.CREATED,
                FrameChangeSource.UI,
                "Maya Patel",
                changedAt,
                null,
                List.of(new FieldChange("frame", "frame", null, "created")));
    }

    private static Frame withLinks(Frame frame, Set<Long> linkedFrameIds) {
        return new Frame(
                frame.frameId(),
                frame.description(),
                frame.status(),
                frame.statusReason(),
                frame.createdAt(),
                frame.updatedAt(),
                frame.version(),
                frame.location(),
                frame.format(),
                frame.commercial(),
                frame.externalReferences(),
                linkedFrameIds);
    }

    private static FieldChange linkChange(long peerId, boolean added) {
        String value = Long.toString(peerId);
        return new FieldChange("linkedFrameIds." + value, "Linked frame", added ? null : value, added ? value : null);
    }

    private static Frame withExternalReferences(
            Frame frame,
            List<FrameExternalReference> externalReferences) {
        return new Frame(
                frame.frameId(),
                frame.description(),
                frame.status(),
                frame.statusReason(),
                frame.createdAt(),
                frame.updatedAt(),
                frame.version(),
                frame.location(),
                frame.format(),
                frame.commercial(),
                externalReferences,
                frame.linkedFrameIds());
    }

    private static Frame withCreatedAt(Frame frame, Instant createdAt) {
        return new Frame(
                frame.frameId(),
                frame.description(),
                frame.status(),
                frame.statusReason(),
                createdAt,
                frame.updatedAt(),
                frame.version(),
                frame.location(),
                frame.format(),
                frame.commercial(),
                frame.externalReferences(),
                frame.linkedFrameIds());
    }
}
