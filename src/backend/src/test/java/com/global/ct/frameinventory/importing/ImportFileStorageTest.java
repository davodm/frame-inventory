package com.global.ct.frameinventory.importing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

class ImportFileStorageTest {

    @TempDir
    private Path tempDirectory;

    @Test
    void enforcesTheByteLimitWhileStagingAndRemovesThePartialFile() {
        ImportFileStorage storage = new ImportFileStorage(tempDirectory.toString());
        MockMultipartFile upload = new MockMultipartFile(
                "file", "large.csv", "text/csv",
                new byte[(int) ImportFileStorage.MAX_FILE_BYTES + 1]);

        assertThatThrownBy(() -> storage.stage(upload))
                .isInstanceOf(ImportFileTooLargeException.class);
        assertThat(tempDirectory.resolve("frame-inventory-imports")).isEmptyDirectory();
    }

    @Test
    void cleanupOnlyDeletesServiceOwnedImportFiles() throws Exception {
        ImportFileStorage storage = new ImportFileStorage(tempDirectory.toString());
        Path directory = tempDirectory.resolve("frame-inventory-imports");
        Files.createDirectories(directory);
        Path stale = Files.writeString(directory.resolve("import-stale.csv"), "header");
        Path unrelated = Files.writeString(directory.resolve("keep.txt"), "keep");

        storage.deleteStaleFiles();

        assertThat(stale).doesNotExist();
        assertThat(unrelated).exists();
    }

    @Test
    void storesOnlyASafeBaseName() {
        assertThat(ImportFileStorage.safeFileName("../../uploads/frames.csv"))
                .isEqualTo("frames.csv");
        assertThat(ImportFileStorage.safeFileName("C:\\uploads\\frames.csv"))
                .isEqualTo("frames.csv");
        assertThat(ImportFileStorage.safeFileName(" ")).isEqualTo("upload.csv");
        assertThatThrownBy(() -> ImportFileStorage.safeFileName("frames\n.csv"))
                .isInstanceOf(InvalidImportFileNameException.class);
    }
}
