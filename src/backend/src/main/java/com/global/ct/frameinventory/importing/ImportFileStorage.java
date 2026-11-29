package com.global.ct.frameinventory.importing;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

@Component
class ImportFileStorage {

    private static final Logger LOGGER = LoggerFactory.getLogger(ImportFileStorage.class);
    static final long MAX_FILE_BYTES = 10L * 1024 * 1024;

    private final Path directory;

    ImportFileStorage(@Value("${app.import.temp-base:${java.io.tmpdir}}") String tempBase) {
        directory = Path.of(tempBase).toAbsolutePath().normalize().resolve("frame-inventory-imports");
    }

    Path stage(MultipartFile file) throws IOException {
        Files.createDirectories(directory);
        Path target = Files.createTempFile(directory, "import-", ".csv");
        try (InputStream source = file.getInputStream();
                OutputStream destination = Files.newOutputStream(target)) {
            byte[] buffer = new byte[8192];
            long copied = 0;
            int read;
            while ((read = source.read(buffer)) != -1) {
                copied += read;
                if (copied > MAX_FILE_BYTES) {
                    throw new ImportFileTooLargeException();
                }
                destination.write(buffer, 0, read);
            }
        } catch (ImportFileTooLargeException exception) {
            Files.deleteIfExists(target);
            throw exception;
        } catch (IOException exception) {
            Files.deleteIfExists(target);
            throw exception;
        }
        return target;
    }

    void delete(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException exception) {
            LOGGER.warn("Could not delete staged import file {}; startup recovery will retry",
                    file.getFileName());
        }
    }

    void deleteStaleFiles() throws IOException {
        Files.createDirectories(directory);
        try (DirectoryStream<Path> files = Files.newDirectoryStream(directory, "import-*.csv")) {
            for (Path file : files) {
                if (Files.isRegularFile(file)) {
                    Files.deleteIfExists(file);
                }
            }
        }
    }

    static String safeFileName(String original) {
        if (original == null || original.isBlank()) {
            return "upload.csv";
        }
        String normalized = original.replace('\\', '/');
        String name = normalized.substring(normalized.lastIndexOf('/') + 1);
        if (name.isBlank()) {
            name = "upload.csv";
        }
        if (name.length() > 255 || name.chars().anyMatch(Character::isISOControl)) {
            throw new InvalidImportFileNameException();
        }
        return name;
    }
}
