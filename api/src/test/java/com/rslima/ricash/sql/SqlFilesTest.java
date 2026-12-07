package com.rslima.ricash.sql;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

import static java.util.stream.Collectors.joining;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SqlFilesTest {

    private static final Path SQL_ROOT = Path.of("src/main/resources/sql");

    /** A {@code sqlFiles.load("…")} call with a literal path, as the repositories make them. */
    private static final Pattern LOAD_CALL = Pattern.compile("\\bsqlFiles\\.load\\(\"([^\"]+)\"\\)");

    private final SqlFiles sqlFiles = new SqlFiles();

    /** Every SQL file on disk, as the path {@link SqlFiles#load} takes (relative to {@code sql/}). */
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
        assertThat(sqlFiles.load("users/find-by-id.sql")).startsWith("SELECT id FROM public.users");
    }

    @Test
    void load_failsNamingTheMissingFile() {
        assertThatThrownBy(() -> sqlFiles.load("users/missing.sql"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("sql/users/missing.sql");
    }

    /** The classpath scan at startup must pick up every file, nested directories included. */
    @Test
    void preloadsEverySqlFile() throws IOException {
        assertThat(allSqlFiles())
                .isNotEmpty()
                .allSatisfy(path -> assertThat(sqlFiles.load(path)).isEqualTo(read(SQL_ROOT.resolve(path))));
    }

    @Test
    void splice_replacesTheMarker() {
        assertThat(sqlFiles.splice("SELECT 1 WHERE true /* f */ ORDER BY 1", "/* f */", "AND x = :x"))
                .isEqualTo("SELECT 1 WHERE true AND x = :x ORDER BY 1");
    }

    @Test
    void splice_failsWhenTheMarkerIsMissing() {
        assertThatThrownBy(() -> sqlFiles.splice("SELECT 1", "/* f */", "AND x = :x"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("/* f */");
    }

    /** A file nothing loads is dead SQL that still looks authoritative. */
    @Test
    void everySqlFileIsLoadedByMainCode() throws IOException {
        final var mainSources = mainSources();

        assertThat(allSqlFiles())
                .isNotEmpty()
                .allSatisfy(path -> assertThat(mainSources).contains("sqlFiles.load(\"" + path + "\")"));
    }

    /**
     * Repositories look statements up when they run them, so a mistyped path
     * would otherwise only fail on the first request that reaches it.
     */
    @Test
    void everyPathMainCodeLoadsHasAFile() throws IOException {
        final var loadedPaths = LOAD_CALL.matcher(mainSources()).results().map(m -> m.group(1)).toList();

        assertThat(loadedPaths).isNotEmpty();
        assertThat(allSqlFiles()).containsAll(loadedPaths);
    }

    private static String mainSources() throws IOException {
        try (var files = Files.walk(Path.of("src/main/java"))) {
            return files.filter(p -> p.toString().endsWith(".java"))
                    .map(SqlFilesTest::read)
                    .collect(joining("\n"));
        }
    }

    private static String read(Path path) {
        try {
            return Files.readString(path);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
