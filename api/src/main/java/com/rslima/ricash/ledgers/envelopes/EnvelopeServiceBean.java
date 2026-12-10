package com.rslima.ricash.ledgers.envelopes;

import com.rslima.ricash.ledgers.LedgerAccess;
import com.rslima.ricash.ledgers.TreeMerge;
import com.rslima.ricash.ledgers.accounts.AccountNode;
import com.rslima.ricash.ledgers.accounts.AccountRef;
import com.rslima.ricash.ledgers.accounts.AccountRepository;
import com.rslima.ricash.ledgers.envelopes.EnvelopeAllocationRepository.MonthlyActivity;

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
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SequencedMap;
import java.util.SequencedSet;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@RequiredArgsConstructor
@Slf4j
public class EnvelopeServiceBean implements EnvelopeService {
    private final EnvelopeRepository envelopeRepository;
    private final EnvelopeAllocationRepository allocationRepository;
    private final EnvelopeAccountMappingRepository mappingRepository;
    private final LedgerAccess ledgerAccess;
    private final AccountRepository accountRepository;
    private final TreeMerge treeMerge;
    private final Clock clock;

    @Override
    public Page<Envelope> listLedgerEnvelopes(String userId, String ledgerSlug, Pageable pageRequest) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);
        return envelopeRepository.listLedgerEnvelopes(ledger.id(), pageRequest);
    }

    @Override
    public Optional<Envelope> find(String userId, String ledgerSlug, String envelopeId) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);
        return envelopeRepository.findById(ledger.id(), envelopeId);
    }

    @Override
    @Transactional
    public Envelope create(String userId, String ledgerSlug, CreateEnvelopeRequest request) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);
        validateParent(ledger.id(), null, request.parentEnvelopeId());

        final var envelope = new Envelope(
                UuidCreator.getTimeOrderedEpoch().toString(),
                request.name(),
                request.description(),
                request.currency(),
                request.type(),
                EnvelopeStatus.ACTIVE,
                Instant.now(clock),
                request.parentEnvelopeId(),
                List.of()
        );

        final var created = envelopeRepository.create(ledger.id(), envelope);
        log.info("Created envelope {} in ledger {}", created.id(), ledger.slug());
        return created;
    }

    @Override
    @Transactional
    public Envelope update(String userId, String ledgerSlug, String envelopeId, UpdateEnvelopeRequest request) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);

        final var existing = envelopeRepository.findById(ledger.id(), envelopeId)
                .orElseThrow(() -> new EnvelopeNotFoundException(envelopeId));
        validateParent(ledger.id(), envelopeId, request.parentEnvelopeId());
        if (!existing.currency().equals(request.currency())
                && (envelopeRepository.hasTransactionEntries(envelopeId)
                    || !allocationRepository.findByEnvelopeId(envelopeId).isEmpty())) {
            throw new EnvelopeCurrencyLockedException(envelopeId);
        }

        final var updated = envelopeRepository.update(
                ledger.id(),
                envelopeId,
                request.name(),
                request.description(),
                request.type(),
                request.currency(),
                request.status(),
                request.parentEnvelopeId()
        );
        log.info("Updated envelope {} in ledger {}", envelopeId, ledger.slug());
        return updated;
    }

    @Override
    @Transactional
    public void delete(String userId, String ledgerSlug, String envelopeId) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);

        envelopeRepository.findById(ledger.id(), envelopeId)
                .orElseThrow(() -> new EnvelopeNotFoundException(envelopeId));

        // Collect all envelope IDs to delete (envelope + all descendants)
        List<String> envelopeIdsToDelete = new ArrayList<>(collectSubtreeIds(ledger.id(), envelopeId));

        // Check if any of the envelopes have transaction entries
        for (String id : envelopeIdsToDelete) {
            if (envelopeRepository.hasTransactionEntries(id)) {
                throw new EnvelopeHasTransactionsException(id);
            }
        }

        // Delete in reverse order (children first)
        Collections.reverse(envelopeIdsToDelete);
        for (String id : envelopeIdsToDelete) {
            // Delete allocations first
            allocationRepository.deleteByEnvelopeId(id);
            // Delete account mappings
            mappingRepository.deleteByEnvelopeId(id);
            // Delete the envelope
            envelopeRepository.delete(ledger.id(), id);
        }
        log.info("Deleted envelope {} and {} descendant(s) in ledger {}",
                envelopeId, envelopeIdsToDelete.size() - 1, ledger.slug());
    }

    @Override
    @Transactional
    public List<Envelope> copyEnvelopes(String userId, String ledgerSlug, String sourceLedgerSlug) {
        final var target = ledgerAccess.requireLedger(userId, ledgerSlug);
        final var source = ledgerAccess.findLedger(userId, sourceLedgerSlug)
                .orElseThrow(() -> new IllegalArgumentException("Source ledger not found: " + sourceLedgerSlug));
        if (source.id().equals(target.id())) {
            throw new IllegalArgumentException("A ledger cannot copy envelopes from itself");
        }

        final Map<TreeMerge.SiblingKey, String> targetIdsBySibling = new HashMap<>();
        for (var envelope : envelopeRepository.findAllByLedger(target.id())) {
            targetIdsBySibling.putIfAbsent(treeMerge.siblingKey(envelope.parentEnvelopeId(), envelope.name()),
                    envelope.id());
        }

        final List<Envelope> created = new ArrayList<>();
        final Map<String, String> targetIdBySourceId = new HashMap<>();
        final var sourceEnvelopes = treeMerge.topDown(envelopeRepository.findAllByLedger(source.id()),
                Envelope::id, Envelope::parentEnvelopeId);
        for (var envelope : sourceEnvelopes) {
            // Null for a root, and for an envelope whose parent is outside the source ledger.
            final var targetParentId = targetIdBySourceId.get(envelope.parentEnvelopeId());
            final var key = treeMerge.siblingKey(targetParentId, envelope.name());

            var targetId = targetIdsBySibling.get(key);
            if (targetId == null) {
                final var copy = envelopeRepository.create(target.id(), new Envelope(
                        UuidCreator.getTimeOrderedEpoch().toString(),
                        envelope.name(),
                        envelope.description(),
                        envelope.currency(),
                        envelope.type(),
                        envelope.status(),
                        Instant.now(clock),
                        targetParentId,
                        List.of()
                ));
                created.add(copy);
                targetId = copy.id();
                targetIdsBySibling.put(key, targetId);
            }
            targetIdBySourceId.put(envelope.id(), targetId);
        }

        final int linked = linkMatchingAccounts(source.id(), target.id(), targetIdBySourceId);
        log.info("Copied {} envelope(s) from ledger {} into ledger {} ({} already present), linked {} account(s)",
                created.size(), source.slug(), target.slug(), sourceEnvelopes.size() - created.size(), linked);
        return created;
    }

    /**
     * Re-creates the source ledger's account-to-envelope links in the target:
     * the link goes to the target account at the same tree path as the source
     * account, and to the target envelope the source envelope was copied or
     * merged into. A target account that already has a link keeps it.
     *
     * @return the number of links created
     */
    private int linkMatchingAccounts(String sourceLedgerId, String targetLedgerId,
                                     Map<String, String> targetEnvelopeBySourceEnvelope) {
        final var sourceLinks = mappingRepository.findAllMappingsForLedger(sourceLedgerId);
        if (sourceLinks.isEmpty()) {
            return 0;
        }
        final var sourceAccountPaths = treeMerge.paths(accountRepository.listAccountNodes(sourceLedgerId),
                AccountNode::id, AccountNode::parentAccountId, AccountNode::name);
        final Map<List<String>, String> targetAccountByPath = new HashMap<>();
        treeMerge.paths(accountRepository.listAccountNodes(targetLedgerId),
                        AccountNode::id, AccountNode::parentAccountId, AccountNode::name)
                .forEach((accountId, path) -> targetAccountByPath.putIfAbsent(path, accountId));
        final Set<String> linkedAccounts = new HashSet<>(mappingRepository.findAllMappingsForLedger(targetLedgerId).keySet());

        int linked = 0;
        for (var link : sourceLinks.entrySet()) {
            final var path = sourceAccountPaths.get(link.getKey());
            final var accountId = path == null ? null : targetAccountByPath.get(path);
            final var envelopeId = targetEnvelopeBySourceEnvelope.get(link.getValue());
            if (accountId != null && envelopeId != null && linkedAccounts.add(accountId)) {
                mappingRepository.addMapping(envelopeId, accountId);
                linked++;
            }
        }
        return linked;
    }

    @Override
    @Transactional
    public EnvelopeAllocation allocate(String userId, String ledgerSlug, String envelopeId, AllocateEnvelopeRequest request) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);

        envelopeRepository.findById(ledger.id(), envelopeId)
                .orElseThrow(() -> new EnvelopeNotFoundException(envelopeId));

        final var allocation = allocationRepository.upsert(
                envelopeId,
                request.year(),
                request.month(),
                request.allocatedAmount(),
                request.notes(),
                Instant.now(clock)
        );
        log.info("Allocated envelope {} for {}-{} in ledger {}",
                envelopeId, request.year(), String.format("%02d", request.month()), ledger.slug());
        return allocation;
    }

    @Override
    public EnvelopeBalance getBalance(String userId, String ledgerSlug, String envelopeId, int year, int month) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);

        final var envelope = envelopeRepository.findById(ledger.id(), envelopeId)
                .orElseThrow(() -> new EnvelopeNotFoundException(envelopeId));

        var activity = allocationRepository.findMonthlyActivityByEnvelope(envelopeId, year, month);
        return balanceFromActivity(envelope, activityByMonthIndex(activity), year, month);
    }

    @Override
    public List<EnvelopeBalance> getBudgetSummary(String userId, String ledgerSlug, int year, int month) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);

        // One query for the envelopes and one for all their monthly activity,
        // replacing the former two-queries-per-envelope-month recursion.
        var envelopes = envelopeRepository.findAllByLedger(ledger.id());
        Map<String, List<MonthlyActivity>> activityByEnvelope = allocationRepository
                .findMonthlyActivityByLedger(ledger.id(), year, month).stream()
                .collect(Collectors.groupingBy(MonthlyActivity::envelopeId));

        return envelopes.stream()
                .map(envelope -> balanceFromActivity(
                        envelope,
                        activityByMonthIndex(activityByEnvelope.getOrDefault(envelope.id(), List.of())),
                        year, month))
                .toList();
    }

    @Override
    public List<String> getEnvelopeAccounts(String userId, String ledgerSlug, String envelopeId) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);

        envelopeRepository.findById(ledger.id(), envelopeId)
                .orElseThrow(() -> new EnvelopeNotFoundException(envelopeId));

        return mappingRepository.findByEnvelopeId(envelopeId).stream()
                .map(EnvelopeAccountMapping::accountId)
                .toList();
    }

    @Override
    @Transactional
    public void setEnvelopeAccounts(String userId, String ledgerSlug, String envelopeId, List<String> accountIds) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);

        envelopeRepository.findById(ledger.id(), envelopeId)
                .orElseThrow(() -> new EnvelopeNotFoundException(envelopeId));

        // The mapping rewrite deletes existing mappings by account id, so a
        // foreign account id must be rejected before anything is touched.
        Set<String> owned = accountRepository.findRefsByIds(ledger.id(), accountIds).stream()
                .map(AccountRef::id)
                .collect(Collectors.toSet());
        for (String accountId : accountIds) {
            if (!owned.contains(accountId)) {
                throw new IllegalArgumentException("Account not found: " + accountId);
            }
        }

        mappingRepository.setMappingsForEnvelope(envelopeId, accountIds);
        log.info("Mapped {} account(s) to envelope {} in ledger {}", accountIds.size(), envelopeId, ledger.slug());
    }

    @Override
    public Map<String, String> getAllEnvelopeMappings(String userId, String ledgerSlug) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);
        return mappingRepository.findAllMappingsForLedger(ledger.id());
    }

    @Override
    public SequencedMap<String, BigDecimal> getToBeBudgeted(String userId, String ledgerSlug, int year, int month) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);

        // Income and allocations per currency; a currency is never mixed with another.
        Map<String, BigDecimal> income = allocationRepository.calculateIncomeForPeriod(ledger.id(), year, month);
        Map<String, BigDecimal> allocated = allocationRepository.sumAllocatedForPeriod(ledger.id(), year, month);

        Set<String> others = new TreeSet<>(income.keySet());
        others.addAll(allocated.keySet());
        others.remove(ledger.currency());

        // To Be Budgeted = Income - Allocated, the ledger's currency first
        SequencedMap<String, BigDecimal> toBeBudgeted = new LinkedHashMap<>();
        Stream.concat(Stream.of(ledger.currency()), others.stream())
                .forEach(currency -> toBeBudgeted.put(currency, income.getOrDefault(currency, BigDecimal.ZERO)
                        .subtract(allocated.getOrDefault(currency, BigDecimal.ZERO))));
        return toBeBudgeted;
    }

    /**
     * Rollover semantics, unchanged from the original month-by-month
     * recursion (pinned by EnvelopeRolloverGoldenTest):
     * only months with an allocation or spending count as active; the carry
     * starts at the beginning of the run of consecutive active months
     * immediately preceding the target (nothing rolls across a gap month);
     * each month carries forward max(rollover + allocated - spent, 0);
     * months before 2020-01 are never considered (repository floor).
     */
    private EnvelopeBalance balanceFromActivity(Envelope envelope, Map<Integer, MonthlyActivity> byMonth, int year, int month) {
        var current = byMonth.get(monthIndex(year, month));
        BigDecimal allocated = current != null ? current.allocated() : BigDecimal.ZERO;
        BigDecimal spent = current != null ? current.spent() : BigDecimal.ZERO;
        BigDecimal rollover = rolloverInto(byMonth, monthIndex(year, month));

        // Available = Rollover + Allocated - Spent
        BigDecimal available = rollover.add(allocated).subtract(spent);

        return new EnvelopeBalance(envelope.id(), envelope.currency(), year, month, rollover, allocated, spent,
                available);
    }

    private BigDecimal rolloverInto(Map<Integer, MonthlyActivity> byMonth, int targetIndex) {
        int runStart = targetIndex;
        while (byMonth.containsKey(runStart - 1)) {
            runStart--;
        }

        BigDecimal carry = BigDecimal.ZERO;
        for (int monthIdx = runStart; monthIdx < targetIndex; monthIdx++) {
            var activity = byMonth.get(monthIdx);
            BigDecimal available = carry.add(activity.allocated()).subtract(activity.spent());
            carry = available.max(BigDecimal.ZERO);
        }
        return carry;
    }

    private Map<Integer, MonthlyActivity> activityByMonthIndex(List<MonthlyActivity> rows) {
        return rows.stream()
                // A month with neither allocation nor spending behaves as a gap.
                .filter(row -> row.allocated().signum() != 0 || row.spent().signum() != 0)
                .collect(Collectors.toMap(row -> monthIndex(row.periodYear(), row.periodMonth()), row -> row));
    }

    private static int monthIndex(int year, int month) {
        return year * 12 + (month - 1);
    }

    /**
     * A parent must be another envelope of the same ledger, and (on update)
     * not the envelope itself or one of its descendants: a parent cycle would
     * make the subtree walk below never finish.
     *
     * @param envelopeId the envelope being updated, or null on create
     */
    private void validateParent(String ledgerId, String envelopeId, String parentEnvelopeId) {
        if (parentEnvelopeId == null) {
            return;
        }
        if (envelopeRepository.findIdsIn(ledgerId, List.of(parentEnvelopeId)).isEmpty()) {
            throw new IllegalArgumentException("Parent envelope not found: " + parentEnvelopeId);
        }
        if (envelopeId != null && collectSubtreeIds(ledgerId, envelopeId).contains(parentEnvelopeId)) {
            throw new IllegalArgumentException(
                    "An envelope cannot be its own parent or be moved under one of its descendants");
        }
    }

    /**
     * The envelope and all of its descendants, parents before children. The
     * visited set makes the walk terminate even if stored data holds a cycle.
     */
    private SequencedSet<String> collectSubtreeIds(String ledgerId, String envelopeId) {
        SequencedSet<String> visited = new LinkedHashSet<>();
        collectSubtreeIds(ledgerId, envelopeId, visited);
        return visited;
    }

    private void collectSubtreeIds(String ledgerId, String envelopeId, SequencedSet<String> visited) {
        if (!visited.add(envelopeId)) {
            return;
        }
        for (String childId : envelopeRepository.findChildEnvelopeIds(ledgerId, envelopeId)) {
            collectSubtreeIds(ledgerId, childId, visited);
        }
    }

}
