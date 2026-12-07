package com.rslima.ricash.ledgers.accounts;

import com.rslima.ricash.sql.SqlFiles;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@RequiredArgsConstructor
@Slf4j
public class AccountJdbcRepository implements AccountRepository {
    private static final String LIST_LEDGER_ACCOUNTS = SqlFiles.load("accounts/list-ledger-accounts.sql");
    private static final String COUNT_LEDGER_ACCOUNTS = SqlFiles.load("accounts/count-ledger-accounts.sql");
    private static final String FIND_BY_ID = SqlFiles.load("accounts/find-by-id.sql");
    private static final String FIND_REFS_BY_IDS = SqlFiles.load("accounts/find-refs-by-ids.sql");
    private static final String CREATE = SqlFiles.load("accounts/create.sql");
    private static final String UPDATE = SqlFiles.load("accounts/update.sql");
    private static final String EXISTS_BY_SLUG = SqlFiles.load("accounts/exists-by-slug.sql");
    private static final String FIND_CHILD_ACCOUNT_IDS = SqlFiles.load("accounts/find-child-account-ids.sql");
    private static final String HAS_TRANSACTIONS = SqlFiles.load("accounts/has-transactions.sql");
    private static final String DELETE = SqlFiles.load("accounts/delete.sql");
    private static final String GET_BALANCE_SUMMARY = SqlFiles.load("accounts/get-balance-summary.sql");

    private final JdbcClient jdbcClient;

    @Override
    public Page<Account> listLedgerAccounts(String ledgerId, Pageable pageRequest) {
        final var dbAccounts = jdbcClient.sql(LIST_LEDGER_ACCOUNTS)
                .param("ledgerId", ledgerId)
                .param("offset", pageRequest.getOffset())
                .param("limit", pageRequest.getPageSize())
                .query(DBAccount.class)
                .list();

        final var total = jdbcClient.sql(COUNT_LEDGER_ACCOUNTS)
                .param("ledgerId", ledgerId)
                .query(Long.class)
                .single();

        List<Account> accounts = dbAccounts.stream()
                .map(DBAccount::toAccount)
                .toList();

        return new PageImpl<>(accounts, pageRequest, total);
    }

    @Override
    public Optional<Account> findById(String ledgerId, String accountId) {
        return jdbcClient.sql(FIND_BY_ID)
                .param("ledgerId", ledgerId)
                .param("accountId", accountId)
                .query(DBAccount.class)
                .optional()
                .map(DBAccount::toAccount);
    }

    @Override
    public List<AccountRef> findRefsByIds(String ledgerId, Collection<String> accountIds) {
        if (accountIds.isEmpty()) {
            return List.of();
        }
        return jdbcClient.sql(FIND_REFS_BY_IDS)
                .param("ledgerId", ledgerId)
                .param("accountIds", List.copyOf(accountIds))
                .query(AccountRef.class)
                .list();
    }

    @Override
    public Account create(String ledgerId, Account account) {
        jdbcClient.sql(CREATE)
                .param("id", account.id())
                .param("ledgerId", ledgerId)
                .param("parentAccountId", account.parentAccountId())
                .param("slug", account.slug())
                .param("name", account.name())
                .param("description", account.description())
                .param("currency", account.currency())
                .param("type", account.type().name())
                .param("status", account.status().name())
                .param("createdAt", Timestamp.from(account.createdAt()))
                .update();

        return account;
    }

    @Override
    public Account update(String ledgerId, String accountId, String name, String description, AccountType type, String currency, String parentAccountId) {
        jdbcClient.sql(UPDATE)
                .param("ledgerId", ledgerId)
                .param("accountId", accountId)
                .param("name", name)
                .param("description", description)
                .param("type", type.name())
                .param("currency", currency)
                .param("parentAccountId", parentAccountId)
                .update();

        return findById(ledgerId, accountId).orElseThrow();
    }

    @Override
    public boolean existsBySlug(String ledgerId, String slug) {
        return jdbcClient.sql(EXISTS_BY_SLUG)
                .param("ledgerId", ledgerId)
                .param("slug", slug)
                .query(Long.class)
                .single() > 0;
    }

    @Override
    public List<String> findChildAccountIds(String ledgerId, String accountId) {
        return jdbcClient.sql(FIND_CHILD_ACCOUNT_IDS)
                .param("ledgerId", ledgerId)
                .param("accountId", accountId)
                .query(String.class)
                .list();
    }

    @Override
    public boolean hasTransactions(String accountId) {
        return jdbcClient.sql(HAS_TRANSACTIONS)
                .param("accountId", accountId)
                .query(Long.class)
                .single() > 0;
    }

    @Override
    public void delete(String ledgerId, String accountId) {
        jdbcClient.sql(DELETE)
                .param("ledgerId", ledgerId)
                .param("accountId", accountId)
                .update();
    }

    record DBBalanceEntry(String currency, BigDecimal netBalance) {
    }

    @Override
    public BalanceSummary getBalanceSummary(String ledgerId) {
        var entries = jdbcClient.sql(GET_BALANCE_SUMMARY)
                .param("ledgerId", ledgerId)
                .query(DBBalanceEntry.class)
                .list();

        Map<String, BigDecimal> balanceByCurrency = new HashMap<>();
        for (var entry : entries) {
            balanceByCurrency.put(entry.currency(), entry.netBalance());
        }
        return new BalanceSummary(balanceByCurrency);
    }
}
