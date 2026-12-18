package com.rslima.ricash.users;

import com.rslima.ricash.TestRicashApplication;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/**
 * The migrated schema holds what renaming a user relies on, for every table
 * that references users, including tables added later: moving a pre-V17 user
 * (keyed by their old preferred_username) to their token subject is now one
 * UPDATE of users.id run by hand (CLAUDE.md, Known Follow-ups), and every row
 * they own must follow it.
 */
@SpringBootTest
@Import(TestRicashApplication.class)
class UserIdColumnsTest {

    @Autowired
    private JdbcClient jdbcClient;

    @Test
    void everyForeignKeyToUsers_followsARenamedUser() {
        var foreignKeys = jdbcClient.sql("""
                        SELECT conrelid::regclass::text AS referencing_table, confupdtype::text AS on_update
                        FROM pg_constraint
                        WHERE contype = 'f' AND confrelid = 'public.users'::regclass
                        """)
                .query((rs, n) -> tuple(rs.getString("referencing_table"), rs.getString("on_update")))
                .list();

        assertThat(foreignKeys)
                .contains(tuple("ledgers", "c"), tuple("exchange_rates", "c"))
                // 'c' = ON UPDATE CASCADE; anything else would strand the rows on a rename.
                .allSatisfy(foreignKey -> assertThat(foreignKey.toList().get(1)).isEqualTo("c"));
    }

    @Test
    void everyUserIdColumn_holdsAFullOidcSubject() {
        // OIDC allows subjects of up to 255 ASCII characters.
        var columns = jdbcClient.sql("""
                        SELECT a.attrelid::regclass::text || '.' || a.attname AS col,
                               information_schema._pg_char_max_length(a.atttypid, a.atttypmod) AS length
                        FROM pg_constraint c
                        JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = ANY (c.conkey)
                        WHERE c.contype = 'f' AND c.confrelid = 'public.users'::regclass
                        UNION ALL
                        SELECT 'users.id', character_maximum_length
                        FROM information_schema.columns
                        WHERE table_schema = 'public' AND table_name = 'users' AND column_name = 'id'
                        """)
                .query((rs, n) -> tuple(rs.getString("col"), rs.getInt("length")))
                .list();

        assertThat(columns)
                .contains(tuple("users.id", 255), tuple("ledgers.user_id", 255), tuple("exchange_rates.user_id", 255))
                .allSatisfy(column -> assertThat(column.toList().get(1)).isEqualTo(255));
    }
}
