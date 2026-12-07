package com.rslima.ricash.sql;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static java.util.stream.Collectors.joining;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SqlFilesTest {

    private static final Path SQL_ROOT = Path.of("src/main/resources/sql");

    /** Every SQL file, as the path {@link SqlFiles#load} takes (relative to {@code sql/}). */
    static List<String> allSqlFiles() throws IOException {
        try (var files = Files.walk(SQL_ROOT)) {
            return files.filter(p -> p.toString().endsWith(".sql"))
                    .map(p -> SQL_ROOT.relativize(p).toString().replace('\\', '/'))
                    .sorted()
                    .toList();
        }
    }

    @Test
    void load_returnsTheFileContents() {
        assertThat(SqlFiles.load("users/find-by-id.sql")).startsWith("SELECT id FROM public.users");
    }

    @Test
    void load_failsNamingTheMissingFile() {
        assertThatThrownBy(() -> SqlFiles.load("users/missing.sql"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("sql/users/missing.sql");
    }

    @Test
    void splice_replacesTheMarker() {
        assertThat(SqlFiles.splice("SELECT 1 WHERE true /* f */ ORDER BY 1", "/* f */", "AND x = :x"))
                .isEqualTo("SELECT 1 WHERE true AND x = :x ORDER BY 1");
    }

    @Test
    void splice_failsWhenTheMarkerIsMissing() {
        assertThatThrownBy(() -> SqlFiles.splice("SELECT 1", "/* f */", "AND x = :x"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("/* f */");
    }

    /** A file nothing loads is dead SQL that still looks authoritative. */
    @Test
    void everySqlFileIsLoadedByMainCode() throws IOException {
        final String mainSources;
        try (var files = Files.walk(Path.of("src/main/java"))) {
            mainSources = files.filter(p -> p.toString().endsWith(".java"))
                    .map(SqlFilesTest::read)
                    .collect(joining("\n"));
        }

        assertThat(allSqlFiles())
                .isNotEmpty()
                .allSatisfy(path -> assertThat(mainSources).contains("SqlFiles.load(\"" + path + "\")"));
    }

    private static String read(Path path) {
        try {
            return Files.readString(path);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
