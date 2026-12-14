package com.rslima.ricash.ledgers;

import com.rslima.ricash.ledgers.accounts.Account;
import com.rslima.ricash.ledgers.accounts.DBAccount;
import com.rslima.ricash.sql.SqlFiles;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static java.util.stream.Collectors.groupingBy;

@RequiredArgsConstructor
public class LedgerJdbcRepository implements LedgerRepository {
    private final JdbcClient jdbcClient;
    private final SqlFiles sqlFiles;

    @Override
    public Page<Ledger> listUserLedgers(String userId, Pageable pageRequest) {
        final var dbLedgers = jdbcClient.sql(sqlFiles.load("ledgers/list-user-ledgers.sql"))
                .param("userId", userId)
                .param("offset", pageRequest.getOffset())
                .param("limit", pageRequest.getPageSize())
                .query(DBLedger.class)
                .list();

        // One account query for the whole page, scoped to the page's ledgers.
        final Map<String, List<DBAccount>> accountsByLedger = dbLedgers.isEmpty()
                ? Map.of()
                : jdbcClient.sql(sqlFiles.load("ledgers/find-accounts-for-ledgers.sql"))
                        .param("ledgerIds", dbLedgers.stream().map(DBLedger::id).toList())
                        .query(DBAccount.class)
                        .list()
                        .stream()
                        .collect(groupingBy(DBAccount::ledgerId));

        final List<Ledger> result = dbLedgers.stream()
                .map(ledger -> toLedger(ledger,
                        buildAccountForest(accountsByLedger.getOrDefault(ledger.id(), List.of()))))
                .toList();

        final var total = jdbcClient.sql(sqlFiles.load("ledgers/count-user-ledgers.sql"))
                .param("userId", userId)
                .query(Long.class)
                .single();

        return new PageImpl<>(result, pageRequest, total);
    }

    record DBLedger(String id, String userId, String slug, String name, String description, String currency, Instant createdAt) {
    }

    /** Loads one ledger of the user together with its account forest. */
    @Override
    public Optional<Ledger> findBySlug(String userId, String slug) {
        final var dbLedger = jdbcClient.sql(sqlFiles.load("ledgers/find-by-slug.sql"))
                .param("userId", userId)
                .param("slug", slug)
                .query(DBLedger.class)
                .optional();

        return dbLedger.map(ledger -> {
            final var dbLedgerAccounts = jdbcClient.sql(sqlFiles.load("ledgers/find-ledger-accounts.sql"))
                    .param("ledgerId", ledger.id())
                    .query(DBAccount.class)
                    .list();

            return toLedger(ledger, buildAccountForest(dbLedgerAccounts));
        });
    }

    @Override
    public Optional<LedgerRef> findRefBySlug(String userId, String slug) {
        return jdbcClient.sql(sqlFiles.load("ledgers/find-ref-by-slug.sql"))
                .param("userId", userId)
                .param("slug", slug)
                .query(LedgerRef.class)
                .optional();
    }

    @Override
    public Ledger create(Ledger ledger) {
        jdbcClient.sql(sqlFiles.load("ledgers/create.sql"))
                .param("id", ledger.id())
                .param("userId", ledger.userId())
                .param("slug", ledger.slug())
                .param("name", ledger.name())
                .param("description", ledger.description())
                .param("currency", ledger.currency())
                .param("createdAt", Timestamp.from(ledger.createdAt()))
                .update();

        return ledger;
    }

    @Override
    public Ledger update(String userId, String slug, String name, String description) {
        jdbcClient.sql(sqlFiles.load("ledgers/update.sql"))
                .param("userId", userId)
                .param("slug", slug)
                .param("name", name)
                .param("description", description)
                .update();

        return findBySlug(userId, slug).orElseThrow();
    }

    @Override
    public boolean existsBySlug(String userId, String slug) {
        return jdbcClient.sql(sqlFiles.load("ledgers/exists-by-slug.sql"))
                .param("userId", userId)
                .param("slug", slug)
                .query(Long.class)
                .single() > 0;
    }

    @Override
    public List<String> findIdsByUser(String userId) {
        return jdbcClient.sql(sqlFiles.load("ledgers/find-ids-by-user.sql"))
                .param("userId", userId)
                .query(String.class)
                .list();
    }

    @Override
    public List<LedgerRef> findRefsByUser(String userId) {
        return jdbcClient.sql(sqlFiles.load("ledgers/find-refs-by-user.sql"))
                .param("userId", userId)
                .query((rs, rowNum) -> new LedgerRef(rs.getString("id"), rs.getString("slug"), rs.getString("currency")))
                .list();
    }

    @Override
    public int transfer(String ledgerId, String fromUserId, String toUserId, String slug) {
        return jdbcClient.sql(sqlFiles.load("ledgers/transfer.sql"))
                .param("id", ledgerId)
                .param("fromUserId", fromUserId)
                .param("toUserId", toUserId)
                .param("slug", slug)
                .update();
    }

    @Override
    public void deleteAll(Collection<String> ledgerIds) {
        if (ledgerIds.isEmpty()) {
            return;
        }
        // Foreign-key order: every row goes before the rows it references.
        final var statements = List.of(
                sqlFiles.load("ledgers/delete-transaction-entries.sql"),
                sqlFiles.load("ledgers/delete-transactions.sql"),
                sqlFiles.load("ledgers/delete-envelope-allocations.sql"),
                sqlFiles.load("ledgers/delete-envelope-account-mappings.sql"),
                sqlFiles.load("ledgers/delete-envelopes.sql"),
                sqlFiles.load("ledgers/delete-instruments.sql"),
                sqlFiles.load("ledgers/delete-accounts.sql"),
                sqlFiles.load("ledgers/delete.sql"));
        for (final var statement : statements) {
            jdbcClient.sql(statement)
                    .param("ledgerIds", ledgerIds)
                    .update();
        }
    }

    private static Ledger toLedger(DBLedger dbLedger, List<Account> accountForest) {
        return new Ledger(
                dbLedger.id(),
                dbLedger.userId(),
                dbLedger.slug(),
                dbLedger.name(),
                dbLedger.description(),
                dbLedger.currency(),
                dbLedger.createdAt(),
                accountForest);
    }

    private List<Account> buildAccountForest(List<DBAccount> ledgerAccounts) {

        final var roots = ledgerAccounts.stream()
                .filter(a -> a.parentAccountId() == null)
                .toList();

        final var remainingAccounts = new ArrayList<>(ledgerAccounts);
        remainingAccounts.removeAll(roots);

        return buildTree(roots, remainingAccounts);
    }

    private List<Account> buildTree(List<DBAccount> roots, ArrayList<DBAccount> remainingAccounts) {

        final List<Account> accountForest = new ArrayList<>();

        for (var root : roots) {
            final var children = remainingAccounts.stream()
                    .filter(a -> a.parentAccountId().equals(root.id()))
                    .toList();
            remainingAccounts.removeAll(children);
            Account account = root.toAccount();
            accountForest.add(account);
            account.subAccounts().addAll(buildTree(children, remainingAccounts));
        }

        return accountForest;
    }

}
