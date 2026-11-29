package com.global.ct.frameinventory.importing;

import static org.assertj.core.api.Assertions.assertThat;

import com.global.ct.frameinventory.frame.Frame;
import com.global.ct.frameinventory.frame.FrameImportCandidate;
import jakarta.validation.Validation;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class FrameImportPlannerTest {

    @Test
    void mergesRowsThatAreCurrentlyLinkedEvenWhenTheCsvRemovesTheLink() throws IOException {
        CsvFrameReader.Result file = new CsvFrameReader(
                Validation.buildDefaultValidatorFactory().getValidator(),
                ids -> Set.of(),
                codes -> codes)
                .read(fixture("valid-legacy-rows.csv"));
        CsvFrameReader.ValidRow first = (CsvFrameReader.ValidRow) file.rows().getFirst();
        CsvFrameReader.ValidRow second = (CsvFrameReader.ValidRow) file.rows().get(1);

        List<List<CsvFrameReader.ValidRow>> groups = FrameImportPlanner.plan(file, List.of(
                frame(first, Set.of(second.frameId())),
                frame(second, Set.of(first.frameId()))));

        assertThat(groups).singleElement().satisfies(group -> assertThat(group)
                .extracting(CsvFrameReader.ValidRow::frameId)
                .containsExactly(first.frameId(), second.frameId()));
    }

    @Test
    void mergesRowsConnectedThroughTheSameExistingPeer() throws IOException {
        CsvFrameReader.Result file = new CsvFrameReader(
                Validation.buildDefaultValidatorFactory().getValidator(),
                ids -> Set.of(),
                codes -> codes)
                .read(fixture("valid-legacy-rows.csv"));
        CsvFrameReader.ValidRow first = (CsvFrameReader.ValidRow) file.rows().getFirst();
        CsvFrameReader.ValidRow second = (CsvFrameReader.ValidRow) file.rows().get(1);
        long existingPeer = 2_999_999_999L;

        List<List<CsvFrameReader.ValidRow>> groups = FrameImportPlanner.plan(file, List.of(
                frame(first, Set.of(existingPeer)),
                frame(second, Set.of(existingPeer))));

        assertThat(groups).singleElement().satisfies(group -> assertThat(group)
                .extracting(CsvFrameReader.ValidRow::frameId)
                .containsExactly(first.frameId(), second.frameId()));
    }

    private static Frame frame(CsvFrameReader.ValidRow row, Set<Long> links) {
        FrameImportCandidate candidate = FrameImportCandidate.from(
                row.frameId(), row.createdAt(), row.modifiedAt(), row.input(), links);
        return new Frame(
                candidate.frameId(), null, candidate.status(), candidate.statusReason(),
                candidate.sourceCreatedAt(), candidate.sourceModifiedAt(), 0,
                candidate.location(), candidate.format(), candidate.commercial(),
                candidate.externalReferences(), links);
    }

    private static InputStream fixture(String name) {
        InputStream stream = FrameImportPlannerTest.class.getResourceAsStream("/importing/" + name);
        if (stream == null) {
            throw new IllegalStateException("Missing fixture " + name);
        }
        return stream;
    }
}
