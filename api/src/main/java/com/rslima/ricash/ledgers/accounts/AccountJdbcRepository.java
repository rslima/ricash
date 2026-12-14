package com.rslima.ricash.ledgers.accounts;

import com.rslima.ricash.sql.SqlFiles;
import lombok.RequiredArgsConstructor;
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
public class AccountJdbcRepository implements AccountRepository {
    private final JdbcClient jdbcClient;
    private final SqlFiles sqlFiles;

    @Override
    public Page<Account> listLedgerAccounts(String ledgerId, Pageable pageRequest) {
        final var dbAccounts = jdbcClient.sql(sqlFiles.load("accounts/list-ledger-accounts.sql"))
                .param("ledgerId", ledgerId)
                .param("offset", pageRequest.getOffset())
                .param("limit", pageRequest.getPageSize())
                .query(DBAccount.class)
                .list();

        final var total = jdbcClient.sql(sqlFiles.load("accounts/count-ledger-accounts.sql"))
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
        return jdbcClient.sql(sqlFiles.load("accounts/find-by-id.sql"))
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
        return jdbcClient.sql(sqlFiles.load("accounts/find-refs-by-ids.sql"))
                .param("ledgerId", ledgerId)
                .param("accountIds", List.copyOf(accountIds))
                .query(AccountRef.class)
                .list();
    }

    @Override
    public List<AccountNode> listAccountNodes(String ledgerId) {
        return jdbcClient.sql(sqlFiles.load("accounts/list-account-nodes.sql"))
                .param("ledgerId", ledgerId)
                .query(AccountNode.class)
                .list();
    }

    @Override
    public Account create(String ledgerId, Account account) {
        jdbcClient.sql(sqlFiles.load("accounts/create.sql"))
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
    public Account update(String ledgerId, String accountId, String name, String description, AccountType type, String currency,
                          String parentAccountId, AccountStatus status) {
        jdbcClient.sql(sqlFiles.load("accounts/update.sql"))
                .param("ledgerId", ledgerId)
                .param("accountId", accountId)
                .param("name", name)
                .param("description", description)
                .param("type", type.name())
                .param("currency", currency)
                .param("parentAccountId", parentAccountId)
                .param("status", status.name())
                .update();

        return findById(ledgerId, accountId).orElseThrow();
    }

    @Override
    public boolean existsBySlug(String ledgerId, String slug) {
        return jdbcClient.sql(sqlFiles.load("accounts/exists-by-slug.sql"))
                .param("ledgerId", ledgerId)
                .param("slug", slug)
                .query(Long.class)
                .single() > 0;
    }

    @Override
    public List<String> findChildAccountIds(String ledgerId, String accountId) {
        return jdbcClient.sql(sqlFiles.load("accounts/find-child-account-ids.sql"))
                .param("ledgerId", ledgerId)
                .param("accountId", accountId)
                .query(String.class)
                .list();
    }

    @Override
    public boolean hasTransactions(String accountId) {
        return jdbcClient.sql(sqlFiles.load("accounts/has-transactions.sql"))
                .param("accountId", accountId)
                .query(Long.class)
                .single() > 0;
    }

    @Override
    public void delete(String ledgerId, String accountId) {
        jdbcClient.sql(sqlFiles.load("accounts/delete.sql"))
                .param("ledgerId", ledgerId)
                .param("accountId", accountId)
                .update();
    }

    record DBBalanceEntry(String currency, BigDecimal netBalance) {
    }

    @Override
    public BalanceSummary getBalanceSummary(String ledgerId) {
        var entries = jdbcClient.sql(sqlFiles.load("accounts/get-balance-summary.sql"))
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
