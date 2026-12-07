package com.rslima.ricash.sql;

import com.rslima.ricash.TestRicashApplication;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.namedparam.NamedParameterUtils;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.SQLException;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

/**
 * Has Postgres parse and analyze every SQL file against the Flyway-migrated
 * schema without executing it, so a typo in a table, column or keyword fails
 * here even for a query no other test runs.
 */
@SpringBootTest
@Import(TestRicashApplication.class)
class SqlFilesSchemaTest {

    @Autowired
    private DataSource dataSource;

    @Autowired
    private SqlFiles sqlFiles;

    @TestFactory
    Stream<DynamicTest> everySqlFileIsValidAgainstTheSchema() throws IOException {
        return SqlFilesTest.allSqlFiles().stream()
                .map(path -> dynamicTest(path, () -> describe(sqlFiles.load(path))));
    }

    /** Guards the check itself: describing must reach the server, not just the driver. */
    @Test
    void describe_rejectsAnUnknownColumn() {
        assertThatThrownBy(() -> describe("SELECT no_such_column FROM accounts WHERE id = :id"))
                .isInstanceOf(SQLException.class)
                .hasMessageContaining("no_such_column");
    }

    /**
     * PgJDBC answers {@code getParameterMetaData()} with a server-side
     * Parse/Describe of the statement, which validates it without running it.
     */
    private void describe(String sql) throws SQLException {
        try (var connection = dataSource.getConnection();
             var statement = connection.prepareStatement(NamedParameterUtils.parseSqlStatementIntoString(sql))) {
            statement.getParameterMetaData();
        }
    }
}
