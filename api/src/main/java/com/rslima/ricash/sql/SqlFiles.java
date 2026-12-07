package com.rslima.ricash.sql;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/**
 * Loads the SQL the JDBC repositories run from {@code src/main/resources/sql/}.
 *
 * <p>Each file holds one complete statement using JdbcClient named parameters
 * ({@code :ledgerId}), so it can be opened and run as-is in a database console.
 * Repositories load their files into {@code static final} constants, so a
 * missing file fails the application at startup rather than on first use.
 */
public final class SqlFiles {

    private static final String ROOT = "sql/";

    private SqlFiles() {
    }

    /** Returns the statement stored in {@code sql/<path>} on the classpath. */
    public static String load(String path) {
        try (var in = SqlFiles.class.getClassLoader().getResourceAsStream(ROOT + path)) {
            if (in == null) {
                throw new IllegalStateException("SQL file not found on the classpath: " + ROOT + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read SQL file " + ROOT + path, e);
        }
    }

    /**
     * Replaces {@code marker}, an SQL comment left in a statement where
     * optional predicates belong, with {@code predicates}. The comment keeps
     * the file runnable on its own (unfiltered). Fails if the marker is gone,
     * so an edited file cannot silently drop the predicates.
     */
    public static String splice(String sql, String marker, String predicates) {
        if (!sql.contains(marker)) {
            throw new IllegalStateException("SQL statement has no " + marker + " marker");
        }
        return sql.replace(marker, predicates);
    }
}
