package dev.myvoucher.testsupport;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Windows-safe cleanup for SQLite test directories. File deletion can be briefly delayed after
 * the database pool closes, so retry instead of letting JUnit's one-shot cleanup flake.
 */
public final class TempDirectories {

    private TempDirectories() {
    }

    public static void deleteRecursively(Path directory) {
        if (directory == null || !Files.exists(directory)) {
            return;
        }
        IOException lastFailure = null;
        for (int attempt = 0; attempt < 20 && Files.exists(directory); attempt++) {
            lastFailure = null;
            try (Stream<Path> walk = Files.walk(directory)) {
                List<Path> ordered = walk.sorted(Comparator.reverseOrder()).toList();
                for (Path path : ordered) {
                    try {
                        Files.deleteIfExists(path);
                    } catch (IOException e) {
                        lastFailure = e;
                    }
                }
            } catch (IOException e) {
                lastFailure = e;
            }
            if (!Files.exists(directory)) {
                return;
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        if (Files.exists(directory)) {
            throw new UncheckedIOException(
                    new IOException("Failed to delete temporary test directory: " + directory, lastFailure));
        }
    }
}
