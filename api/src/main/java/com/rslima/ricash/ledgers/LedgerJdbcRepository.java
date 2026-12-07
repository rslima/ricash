package com.rslima.ricash.ledgers;

import com.rslima.ricash.ledgers.accounts.Account;
import com.rslima.ricash.ledgers.accounts.DBAccount;
import com.rslima.ricash.sql.SqlFiles;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static java.util.stream.Collectors.groupingBy;

@RequiredArgsConstructor
@Slf4j
public class LedgerJdbcRepository implements LedgerRepository {
    private static final String LIST_USER_LEDGERS = SqlFiles.load("ledgers/list-user-ledgers.sql");
    private static final String FIND_ACCOUNTS_FOR_LEDGERS = SqlFiles.load("ledgers/find-accounts-for-ledgers.sql");
    private static final String COUNT_USER_LEDGERS = SqlFiles.load("ledgers/count-user-ledgers.sql");
    private static final String FIND_REF_BY_SLUG = SqlFiles.load("ledgers/find-ref-by-slug.sql");
    private static final String FIND_BY_SLUG = SqlFiles.load("ledgers/find-by-slug.sql");
    private static final String FIND_LEDGER_ACCOUNTS = SqlFiles.load("ledgers/find-ledger-accounts.sql");
    private static final String CREATE = SqlFiles.load("ledgers/create.sql");
    private static final String UPDATE = SqlFiles.load("ledgers/update.sql");
    private static final String EXISTS_BY_SLUG = SqlFiles.load("ledgers/exists-by-slug.sql");

    private final JdbcClient jdbcClient;

    @Override
    public Page<Ledger> listUserLedgers(String userId, Pageable pageRequest) {
        final var dbLedgers = jdbcClient.sql(LIST_USER_LEDGERS)
                .param("userId", userId)
                .param("offset", pageRequest.getOffset())
                .param("limit", pageRequest.getPageSize())
                .query(DBLedger.class)
                .list();

        // One account query for the whole page, scoped to the page's ledgers.
        final Map<String, List<DBAccount>> accountsByLedger = dbLedgers.isEmpty()
                ? Map.of()
                : jdbcClient.sql(FIND_ACCOUNTS_FOR_LEDGERS)
                        .param("ledgerIds", dbLedgers.stream().map(DBLedger::id).toList())
                        .query(DBAccount.class)
                        .list()
                        .stream()
                        .collect(groupingBy(DBAccount::ledgerId));

        final List<Ledger> result = dbLedgers.stream()
                .map(ledger -> toLedger(ledger,
                        buildAccountForest(accountsByLedger.getOrDefault(ledger.id(), List.of()))))
                .toList();

        final var total = jdbcClient.sql(COUNT_USER_LEDGERS)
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
        final var dbLedger = jdbcClient.sql(FIND_BY_SLUG)
                .param("userId", userId)
                .param("slug", slug)
                .query(DBLedger.class)
                .optional();

        return dbLedger.map(ledger -> {
            final var dbLedgerAccounts = jdbcClient.sql(FIND_LEDGER_ACCOUNTS)
                    .param("ledgerId", ledger.id())
                    .query(DBAccount.class)
                    .list();

            return toLedger(ledger, buildAccountForest(dbLedgerAccounts));
        });
    }

    @Override
    public Optional<LedgerRef> findRefBySlug(String userId, String slug) {
        return jdbcClient.sql(FIND_REF_BY_SLUG)
                .param("userId", userId)
                .param("slug", slug)
                .query(LedgerRef.class)
                .optional();
    }

    @Override
    public Ledger create(Ledger ledger) {
        jdbcClient.sql(CREATE)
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
        jdbcClient.sql(UPDATE)
                .param("userId", userId)
                .param("slug", slug)
                .param("name", name)
                .param("description", description)
                .update();

        return findBySlug(userId, slug).orElseThrow();
    }

    @Override
    public boolean existsBySlug(String userId, String slug) {
        return jdbcClient.sql(EXISTS_BY_SLUG)
                .param("userId", userId)
                .param("slug", slug)
                .query(Long.class)
                .single() > 0;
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
