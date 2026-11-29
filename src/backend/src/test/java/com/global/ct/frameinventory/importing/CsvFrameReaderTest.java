package com.global.ct.frameinventory.importing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.global.ct.frameinventory.frame.FrameWriteInput;
import jakarta.validation.Validation;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CsvFrameReaderTest {

    private static final Set<String> FORMAT_CODES = Set.of("D6", "DLF");

    @Test
    void readsRealLegacyRowsAfterAnOptionalUtf8Bom() throws IOException {
        CsvFrameReader.Result result = reader(Set.of()).read(withBom(fixture("valid-legacy-rows.csv")), FORMAT_CODES);

        assertThat(result.rows()).hasSize(2).allMatch(CsvFrameReader.ValidRow.class::isInstance);
        CsvFrameReader.ValidRow zeroPadded = (CsvFrameReader.ValidRow) result.rows().getFirst();
        FrameWriteInput zeroPaddedInput = zeroPadded.input();
        assertThat(zeroPadded.line()).isEqualTo(2);
        assertThat(zeroPadded.frameId()).isEqualTo(1_234_925_700L);
        assertThat(zeroPadded.createdAt()).isEqualTo(Instant.parse("2022-10-01T15:22:50Z"));
        assertThat(zeroPadded.modifiedAt()).isEqualTo(Instant.parse("2026-05-11T21:11:41Z"));
        assertThat(zeroPaddedInput.location().siteNo()).isEqualTo("0159");
        assertThat(zeroPaddedInput.location().address())
                .isEqualTo("Lookers Tower A40 Western Ave/Dukes Rd, Acton (Westbound)");
        assertThat(zeroPaddedInput.commercial().impactWeight()).isEqualByComparingTo("1.2624");

        CsvFrameReader.ValidRow blankImpact = (CsvFrameReader.ValidRow) result.rows().get(1);
        assertThat(blankImpact.input().commercial().impactWeight()).isNull();
        assertThat(blankImpact.input().location().coordinates().latitude())
                .isEqualByComparingTo(new BigDecimal("53.45266"));
        assertThat(result.linkGroups()).extracting(CsvFrameReader.LinkGroup::frameIds)
                .containsExactly(Set.of(1_234_925_700L), Set.of(2_000_110_255L));
    }

    @Test
    void readsWinterTimestampsAtTheGmtOffset() throws IOException {
        String winterRow = fixtureLines().get(1)
                .replace("2022-10-01 16:22:50", "2022-01-15 16:22:50")
                .replace("2026-05-11 22:11:41", "2026-01-15 22:11:41");

        var row = reader(Set.of()).read(csv(fixtureHeader(), winterRow), FORMAT_CODES).rows().getFirst();

        assertThat(row).isInstanceOfSatisfying(CsvFrameReader.ValidRow.class, valid -> {
            assertThat(valid.createdAt()).isEqualTo(Instant.parse("2022-01-15T16:22:50Z"));
            assertThat(valid.modifiedAt()).isEqualTo(Instant.parse("2026-01-15T22:11:41Z"));
        });
    }

    @Test
    void rejectsMissingUnknownDuplicateAndBlankHeadersButDoesNotRequireIgnoredHeaders() throws IOException {
        String header = fixtureHeader();

        assertThat(reader(Set.of()).read(csv(header.replace("location,", "")), FORMAT_CODES).rows()).isEmpty();

        assertHeaderIssue(header.replace("impact_weight,", ""), "impact_weight", "MISSING_HEADER");
        assertHeaderIssue(header + ",unexpected", "header[46]", "UNKNOWN_HEADER");
        assertHeaderIssue(header + ",frame_id", "frame_id", "DUPLICATE_HEADER");
        assertHeaderIssue(header + ",", "header", "BLANK_HEADER");
    }

    @Test
    void stopsReadingAStagedFileWithMoreThanTenThousandDataRecords() throws IOException {
        byte[] data = (fixtureHeader() + "\r\n" + "invalid-row\r\n".repeat(10_001))
                .getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> reader(Set.of()).read(new ByteArrayInputStream(data), FORMAT_CODES))
                .hasMessageContaining("10,000");
    }

    @Test
    void marksEveryOccurrenceOfADuplicateFrameIdInvalid() throws IOException {
        String row = fixtureLines().get(1);

        CsvFrameReader.Result result = reader(Set.of()).read(csv(fixtureHeader(), row, row), FORMAT_CODES);

        assertThat(result.rows()).hasSize(2).allSatisfy(rowResult -> {
            assertThat(rowResult).isInstanceOf(CsvFrameReader.InvalidRow.class);
            CsvFrameReader.InvalidRow invalid = (CsvFrameReader.InvalidRow) rowResult;
            assertThat(invalid.frameId()).isEqualTo(1_234_925_700L);
            assertThat(invalid.issues()).anySatisfy(issue -> {
                assertThat(issue.line()).isEqualTo(invalid.line());
                assertThat(issue.frameId()).isEqualTo(1_234_925_700L);
                assertThat(issue.field()).isEqualTo("frame_id");
                assertThat(issue.code()).isEqualTo("DUPLICATE_FRAME_ID");
                assertThat(issue.message()).isEqualTo("frame ID occurs more than once in the file");
            });
        });
        assertThat(result.linkGroups()).isEmpty();
    }

    @Test
    void rejectsOnlyNewFrameIdsInTheApplicationReservedRange() throws IOException {
        long reservedId = 3_000_000_001L;
        String reservedRow = fixtureLines().get(1).replaceFirst("1234925700", Long.toString(reservedId));

        CsvFrameReader.InvalidRow newFrame = (CsvFrameReader.InvalidRow) reader(Set.of())
                .read(csv(fixtureHeader(), reservedRow), FORMAT_CODES).rows().getFirst();
        assertThat(newFrame.issues()).anySatisfy(issue -> {
            assertThat(issue.frameId()).isEqualTo(reservedId);
            assertThat(issue.field()).isEqualTo("frame_id");
            assertThat(issue.code()).isEqualTo("RESERVED_FRAME_ID");
            assertThat(issue.message()).isEqualTo("new frame IDs must be below 3000000000");
        });

        assertThat(reader(Set.of(reservedId)).read(csv(fixtureHeader(), reservedRow), FORMAT_CODES).rows().getFirst())
                .isInstanceOf(CsvFrameReader.ValidRow.class);
    }

    @Test
    void acceptsBlankCoordinatePairsAndReportsPartialOrOutOfRangePairsAsRowIssues() throws IOException {
        String row = fixtureLines().get(1);
        String coordinates = ",-0.28376139,51.52691147,493";

        CsvFrameReader.ValidRow blankPair = (CsvFrameReader.ValidRow) reader(Set.of())
                .read(csv(fixtureHeader(), row.replace(coordinates, ",,,493")), FORMAT_CODES).rows().getFirst();
        assertThat(blankPair.input().location().coordinates()).isNull();

        CsvFrameReader.InvalidRow partialPair = (CsvFrameReader.InvalidRow) reader(Set.of())
                .read(csv(fixtureHeader(), row.replace(coordinates, ",,51.52691147,493")), FORMAT_CODES)
                .rows().getFirst();
        assertThat(partialPair.issues()).anySatisfy(issue -> {
            assertThat(issue.line()).isEqualTo(2);
            assertThat(issue.frameId()).isEqualTo(1_234_925_700L);
            assertThat(issue.field()).isEqualTo("longitude");
            assertThat(issue.code()).isEqualTo("COORDINATE_PAIR_REQUIRED");
        });

        CsvFrameReader.InvalidRow outOfRange = (CsvFrameReader.InvalidRow) reader(Set.of())
                .read(csv(fixtureHeader(), row.replace(coordinates, ",-0.28376139,91,493")), FORMAT_CODES)
                .rows().getFirst();
        assertThat(outOfRange.issues()).anySatisfy(issue -> {
            assertThat(issue.field()).isEqualTo("latitude");
            assertThat(issue.code()).isEqualTo("OUT_OF_RANGE");
            assertThat(issue.message()).doesNotContain("91");
        });
    }

    @Test
    void appliesTheApiStatusReasonRuleToImportedRows() throws IOException {
        String pendingWithoutReason = fixtureLines().get(1).replace(",LIVE,,", ",PENDING,,");

        CsvFrameReader.InvalidRow row = (CsvFrameReader.InvalidRow) reader(Set.of())
                .read(csv(fixtureHeader(), pendingWithoutReason), FORMAT_CODES).rows().getFirst();

        assertThat(row.issues()).anySatisfy(issue -> {
            assertThat(issue.field()).isEqualTo("status_reason");
            assertThat(issue.code()).isEqualTo("REQUIRED_FOR_STATUS");
            assertThat(issue.message()).isEqualTo("must be nonblank for PENDING");
        });
    }

    @Test
    void reportsAnUnknownFormatBeforeLinkGroupsAreBuilt() throws IOException {
        String row = fixtureLines().get(1).replace(",DLF,ROADSIDE,", ",NOT_A_FORMAT,ROADSIDE,");
        CsvFrameReader.InvalidRow invalid = (CsvFrameReader.InvalidRow) reader(Set.of())
                .read(csv(fixtureHeader(), row), FORMAT_CODES).rows().getFirst();

        assertThat(invalid.issues()).anySatisfy(issue -> {
            assertThat(issue.field()).isEqualTo("format");
            assertThat(issue.code()).isEqualTo("UNKNOWN_FORMAT");
        });
    }

    @Test
    void keepsInvalidScalarValuesOutOfIssueMessages() throws IOException {
        String invalidId = "not-a-frame-id";
        String row = fixtureLines().get(1).replaceFirst("1234925700", invalidId);

        CsvFrameReader.InvalidRow invalid = (CsvFrameReader.InvalidRow) reader(Set.of())
                .read(csv(fixtureHeader(), row), FORMAT_CODES).rows().getFirst();

        assertThat(invalid.frameId()).isNull();
        assertThat(invalid.issues()).anySatisfy(issue -> {
            assertThat(issue.field()).isEqualTo("frame_id");
            assertThat(issue.code()).isEqualTo("INVALID_INTEGER");
            assertThat(issue.message()).doesNotContain(invalidId);
        });
    }

    @Test
    void removesLegacySelfLinksAndBuildsConnectedLinkGroups() throws IOException {
        CsvFrameReader.Result result = reader(Set.of()).read(fixture("linked-legacy-rows.csv"), FORMAT_CODES);

        assertThat(result.rows()).hasSize(4).allSatisfy(row -> assertThat(row)
                .isInstanceOf(CsvFrameReader.ValidRow.class));
        assertThat(result.rows()).extracting(row -> ((CsvFrameReader.ValidRow) row).linkedFrameIds())
                .containsExactly(
                        Set.of(2_000_100_024L),
                        Set.of(2_000_100_023L),
                        Set.of(2_000_100_026L),
                        Set.of(2_000_100_025L));
        assertThat(result.linkGroups()).extracting(CsvFrameReader.LinkGroup::frameIds)
                .containsExactly(
                        Set.of(2_000_100_023L, 2_000_100_024L),
                        Set.of(2_000_100_025L, 2_000_100_026L));
    }

    @Test
    void requiresEachLinkedPeerToExistOrBeAValidRowInTheFile() throws IOException {
        long peerId = 999_999_999L;
        String row = fixtureLines().get(1)
                .replace(",5123637,,DM6 V2", ",5123637," + peerId + ",DM6 V2");

        CsvFrameReader.InvalidRow missingPeer = (CsvFrameReader.InvalidRow) reader(Set.of())
                .read(csv(fixtureHeader(), row), FORMAT_CODES).rows().getFirst();
        assertThat(missingPeer.issues()).anySatisfy(issue -> {
            assertThat(issue.field()).isEqualTo("linked_frame_ids");
            assertThat(issue.code()).isEqualTo("LINKED_FRAME_NOT_FOUND");
            assertThat(issue.message()).isEqualTo("each linked frame must exist or be valid in this file");
        });

        CsvFrameReader.Result existingPeer = reader(Set.of(peerId)).read(csv(fixtureHeader(), row), FORMAT_CODES);
        assertThat(existingPeer.rows().getFirst()).isInstanceOf(CsvFrameReader.ValidRow.class);
        assertThat(existingPeer.linkGroups()).extracting(CsvFrameReader.LinkGroup::frameIds)
                .containsExactly(Set.of(1_234_925_700L, peerId));
    }

    @Test
    void rejectsBothInFileEndpointsWhenTheirLinkDeclarationsDisagree() throws IOException {
        java.util.List<String> lines = new String(
                fixture("linked-legacy-rows.csv").readAllBytes(), StandardCharsets.UTF_8).lines().toList();
        String first = lines.get(1);
        String secondWithoutPeer = lines.get(2)
                .replace("\"2000100023,2000100024\"", "2000100024");

        CsvFrameReader.Result result = reader(Set.of()).read(csv(lines.getFirst(), first, secondWithoutPeer), FORMAT_CODES);

        assertThat(result.rows()).hasSize(2).allSatisfy(row -> {
            assertThat(row).isInstanceOf(CsvFrameReader.InvalidRow.class);
            assertThat(((CsvFrameReader.InvalidRow) row).issues())
                    .anyMatch(issue -> issue.code().equals("INCONSISTENT_LINKS"));
        });
        assertThat(result.linkGroups()).isEmpty();
    }

    private static CsvFrameReader reader(Set<Long> existingIds) {
        return new CsvFrameReader(
                Validation.buildDefaultValidatorFactory().getValidator(),
                candidates -> candidates.stream().filter(existingIds::contains).collect(
                        java.util.stream.Collectors.toMap(id -> id, id -> Set.of())));
    }

    private static InputStream fixture(String name) {
        InputStream stream = CsvFrameReaderTest.class.getResourceAsStream("/importing/" + name);
        if (stream == null) {
            throw new IllegalStateException("Missing fixture " + name);
        }
        return stream;
    }

    private static String fixtureHeader() throws IOException {
        return fixtureLines().getFirst();
    }

    private static java.util.List<String> fixtureLines() throws IOException {
        return new String(fixture("valid-legacy-rows.csv").readAllBytes(), StandardCharsets.UTF_8)
                .lines().toList();
    }

    private static InputStream csv(String value) {
        return new ByteArrayInputStream((value + "\r\n").getBytes(StandardCharsets.UTF_8));
    }

    private static InputStream csv(String header, String... rows) {
        return csv(header + "\r\n" + String.join("\r\n", rows));
    }

    private static void assertHeaderIssue(String header, String field, String code) {
        assertThatThrownBy(() -> reader(Set.of()).read(csv(header), FORMAT_CODES))
                .isInstanceOfSatisfying(CsvHeaderValidationException.class,
                        exception -> assertThat(exception.issues())
                                .anySatisfy(issue -> {
                                    assertThat(issue.field()).isEqualTo(field);
                                    assertThat(issue.code()).isEqualTo(code);
                                }));
    }

    private static InputStream withBom(InputStream source) throws IOException {
        byte[] bytes = source.readAllBytes();
        byte[] prefixed = new byte[bytes.length + 3];
        prefixed[0] = (byte) 0xEF;
        prefixed[1] = (byte) 0xBB;
        prefixed[2] = (byte) 0xBF;
        System.arraycopy(bytes, 0, prefixed, 3, bytes.length);
        return new ByteArrayInputStream(prefixed);
    }
}
