package com.rslima.ricash.ledgers.accounts;

import com.rslima.ricash.ledgers.LedgerAccess;
import com.rslima.ricash.ledgers.SlugService;
import com.rslima.ricash.ledgers.TreeMerge;

import com.github.f4b6a3.uuid.UuidCreator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SequencedSet;
import java.util.Set;

@RequiredArgsConstructor
@Slf4j
public class AccountServiceBean implements AccountService {
    private final AccountRepository accountRepository;
    private final LedgerAccess ledgerAccess;
    private final SlugService slugService;
    private final TreeMerge treeMerge;
    private final Clock clock;

    @Override
    public Page<Account> listLedgerAccounts(String userId, String ledgerSlug, Pageable pageRequest) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);
        return accountRepository.listLedgerAccounts(ledger.id(), pageRequest);
    }

    @Override
    public Optional<Account> find(String userId, String ledgerSlug, String accountId) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);
        return accountRepository.findById(ledger.id(), accountId);
    }

    @Override
    @Transactional
    public Account create(String userId, String ledgerSlug, CreateAccountRequest request) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);
        validateParent(ledger.id(), null, request.parentAccountId());

        final var baseSlug = slugService.slugify(request.name());
        final var slug = slugService.uniqueSlug(baseSlug, s -> accountRepository.existsBySlug(ledger.id(), s));

        final var account = new Account(
                UuidCreator.getTimeOrderedEpoch().toString(),
                slug,
                request.name(),
                request.description(),
                request.currency(),
                request.type(),
                AccountStatus.ACTIVE,
                BigDecimal.ZERO,
                Instant.now(clock),
                request.parentAccountId(),
                List.of()
        );

        final var created = accountRepository.create(ledger.id(), account);
        log.info("Created account {} in ledger {}", created.id(), ledger.slug());
        return created;
    }

    @Override
    @Transactional
    public Account update(String userId, String ledgerSlug, String accountId, UpdateAccountRequest request) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);

        final var existing = accountRepository.findById(ledger.id(), accountId)
                .orElseThrow(() -> new AccountNotFoundException(accountId));
        validateParent(ledger.id(), accountId, request.parentAccountId());
        if (!existing.currency().equals(request.currency()) && accountRepository.hasTransactions(accountId)) {
            throw new AccountCurrencyLockedException(accountId);
        }

        // Inactive only leaves the frontend's pickers for new entries: history,
        // balances and reports keep the account, whatever its balance.
        final var status = request.status() != null ? request.status() : existing.status();
        final var updated = accountRepository.update(
                ledger.id(),
                accountId,
                request.name(),
                request.description(),
                request.type(),
                request.currency(),
                request.parentAccountId(),
                status
        );
        log.info("Updated account {} in ledger {} ({})", accountId, ledger.slug(), status);
        return updated;
    }

    @Override
    @Transactional
    public void delete(String userId, String ledgerSlug, String accountId) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);

        // Verify account exists
        accountRepository.findById(ledger.id(), accountId)
                .orElseThrow(() -> new AccountNotFoundException(accountId));

        // Collect all account IDs to delete (account + all descendants)
        List<String> accountIdsToDelete = new ArrayList<>(collectSubtreeIds(ledger.id(), accountId));

        // Check if any of the accounts have transactions
        for (String id : accountIdsToDelete) {
            if (accountRepository.hasTransactions(id)) {
                throw new AccountHasTransactionsException(id);
            }
        }

        // Delete accounts in reverse order (children first)
        Collections.reverse(accountIdsToDelete);
        for (String id : accountIdsToDelete) {
            accountRepository.delete(ledger.id(), id);
        }
        log.info("Deleted account {} and {} descendant(s) in ledger {}",
                accountId, accountIdsToDelete.size() - 1, ledger.slug());
    }

    @Override
    @Transactional
    public List<Account> copyAccounts(String userId, String ledgerSlug, String sourceLedgerSlug) {
        final var target = ledgerAccess.requireLedger(userId, ledgerSlug);
        final var source = ledgerAccess.findLedger(userId, sourceLedgerSlug)
                .orElseThrow(() -> new IllegalArgumentException("Source ledger not found: " + sourceLedgerSlug));
        if (source.id().equals(target.id())) {
            throw new IllegalArgumentException("A ledger cannot copy accounts from itself");
        }

        final Map<TreeMerge.SiblingKey, String> targetIdsBySibling = new HashMap<>();
        final Set<String> takenSlugs = new HashSet<>();
        for (var node : accountRepository.listAccountNodes(target.id())) {
            targetIdsBySibling.putIfAbsent(treeMerge.siblingKey(node.parentAccountId(), node.name()), node.id());
            takenSlugs.add(node.slug());
        }

        final List<Account> created = new ArrayList<>();
        final Map<String, String> targetIdBySourceId = new HashMap<>();
        final var sourceNodes = treeMerge.topDown(accountRepository.listAccountNodes(source.id()),
                AccountNode::id, AccountNode::parentAccountId);
        for (var node : sourceNodes) {
            // Null for a root, and for an account whose parent is outside the source ledger.
            final var targetParentId = targetIdBySourceId.get(node.parentAccountId());
            final var key = treeMerge.siblingKey(targetParentId, node.name());

            var targetId = targetIdsBySibling.get(key);
            if (targetId == null) {
                final var slug = slugService.uniqueSlug(slugService.slugify(node.name()), takenSlugs::contains);
                takenSlugs.add(slug);
                final var account = accountRepository.create(target.id(), new Account(
                        UuidCreator.getTimeOrderedEpoch().toString(),
                        slug,
                        node.name(),
                        node.description(),
                        node.currency(),
                        node.type(),
                        node.status(),
                        BigDecimal.ZERO,
                        Instant.now(clock),
                        targetParentId,
                        List.of()
                ));
                created.add(account);
                targetId = account.id();
                targetIdsBySibling.put(key, targetId);
            }
            targetIdBySourceId.put(node.id(), targetId);
        }

        log.info("Copied {} account(s) from ledger {} into ledger {} ({} already present)",
                created.size(), source.slug(), target.slug(), sourceNodes.size() - created.size());
        return created;
    }

    /**
     * A parent must be another account of the same ledger, and (on update) not
     * the account itself or one of its descendants: a parent cycle would make
     * the account-tree queries and the subtree walk below never finish.
     *
     * @param accountId the account being updated, or null on create
     */
    private void validateParent(String ledgerId, String accountId, String parentAccountId) {
        if (parentAccountId == null) {
            return;
        }
        if (accountRepository.findRefsByIds(ledgerId, List.of(parentAccountId)).isEmpty()) {
            throw new IllegalArgumentException("Parent account not found: " + parentAccountId);
        }
        if (accountId != null && collectSubtreeIds(ledgerId, accountId).contains(parentAccountId)) {
            throw new IllegalArgumentException(
                    "An account cannot be its own parent or be moved under one of its descendants");
        }
    }

    /**
     * The account and all of its descendants, parents before children. The
     * visited set makes the walk terminate even if stored data holds a cycle.
     */
    private SequencedSet<String> collectSubtreeIds(String ledgerId, String accountId) {
        SequencedSet<String> visited = new LinkedHashSet<>();
        collectSubtreeIds(ledgerId, accountId, visited);
        return visited;
    }

    private void collectSubtreeIds(String ledgerId, String accountId, SequencedSet<String> visited) {
        if (!visited.add(accountId)) {
            return;
        }
        for (String childId : accountRepository.findChildAccountIds(ledgerId, accountId)) {
            collectSubtreeIds(ledgerId, childId, visited);
        }
    }

    @Override
    public BalanceSummary getBalanceSummary(String userId, String ledgerSlug) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);
        return accountRepository.getBalanceSummary(ledger.id());
    }

}
