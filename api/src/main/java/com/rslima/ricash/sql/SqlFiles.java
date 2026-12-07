package com.rslima.ricash.sql;

import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * The SQL the JDBC repositories run, read once at startup from every
 * {@code *.sql} file under {@code src/main/resources/sql/}.
 *
 * <p>Each file holds one complete statement using JdbcClient named parameters
 * ({@code :ledgerId}), so it can be opened and run as-is in a database console.
 * Statements are looked up by their path relative to {@code sql/}, e.g.
 * {@code accounts/find-by-id.sql}.
 */
@Component
@Slf4j
public class SqlFiles {

    private static final String ROOT = "classpath:sql/";

    private final Map<String, String> statements;

    public SqlFiles() {
        final var resolver = new PathMatchingResourcePatternResolver(SqlFiles.class.getClassLoader());
        try {
            // Keys are each file's URL minus the root directory's URL, which
            // works the same for a directory, a plain jar and a nested jar.
            final var root = resolver.getResource(ROOT).getURL().toString();
            final var loaded = new HashMap<String, String>();
            for (var resource : resolver.getResources(ROOT + "**/*.sql")) {
                final var url = resource.getURL().toString();
                if (!url.startsWith(root)) {
                    throw new IllegalStateException("SQL file " + url + " is not under " + root);
                }
                loaded.put(url.substring(root.length()), resource.getContentAsString(StandardCharsets.UTF_8));
            }
            if (loaded.isEmpty()) {
                throw new IllegalStateException("No SQL files found under " + root);
            }
            statements = Map.copyOf(loaded);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read the SQL files under " + ROOT, e);
        }
        log.info("Loaded {} SQL files", statements.size());
    }

    /** Returns the statement stored in {@code sql/<path>}. */
    public String load(String path) {
        final var sql = statements.get(path);
        if (sql == null) {
            throw new IllegalStateException("No SQL file sql/" + path);
        }
        return sql;
    }

    /**
     * Replaces {@code marker}, an SQL comment left in a statement where
     * optional predicates belong, with {@code predicates}. The comment keeps
     * the file runnable on its own (unfiltered). Fails if the marker is gone,
     * so an edited file cannot silently drop the predicates.
     */
    public String splice(String sql, String marker, String predicates) {
        if (!sql.contains(marker)) {
            throw new IllegalStateException("SQL statement has no " + marker + " marker");
        }
        return sql.replace(marker, predicates);
    }
}
