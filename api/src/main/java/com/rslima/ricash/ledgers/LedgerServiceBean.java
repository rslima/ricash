package com.rslima.ricash.ledgers;

import com.github.f4b6a3.uuid.UuidCreator;
import com.rslima.ricash.ledgers.accounts.AccountService;
import com.rslima.ricash.ledgers.envelopes.EnvelopeService;
import com.rslima.ricash.ledgers.instruments.InstrumentService;
import com.rslima.ricash.users.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

@RequiredArgsConstructor
@Slf4j
public class LedgerServiceBean implements LedgerService {
    private final LedgerRepository ledgerRepository;
    private final SlugService slugService;
    private final UserRepository userRepository;
    private final AccountService accountService;
    private final EnvelopeService envelopeService;
    private final InstrumentService instrumentService;
    private final LedgerAccess ledgerAccess;
    private final Clock clock;

    @Override
    public Page<Ledger> listUserLedgers(String userId, Pageable pageRequest) {
        return ledgerRepository.listUserLedgers(userId, pageRequest);
    }

    @Override
    public Optional<Ledger> findBySlug(String userId, String slug) {
        return ledgerRepository.findBySlug(userId, slug);
    }

    @Override
    @Transactional
    public Ledger create(String userId, CreateLedgerRequest request) {
        final var sources = Stream.of(request.copyAccountsFrom(), request.copyEnvelopesFrom(),
                        request.copyInstrumentsFrom())
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        for (var source : sources) {
            if (ledgerRepository.findRefBySlug(userId, source).isEmpty()) {
                throw new IllegalArgumentException("Source ledger not found: " + source);
            }
        }

        if (userRepository.findById(userId).isEmpty()) {
            userRepository.create(userId);
            log.info("Provisioned a new user");
        }

        final var baseSlug = slugService.slugify(request.name());
        final var slug = slugService.uniqueSlug(baseSlug, s -> ledgerRepository.existsBySlug(userId, s));

        final var ledger = new Ledger(
                UuidCreator.getTimeOrderedEpoch().toString(),
                userId,
                slug,
                request.name(),
                request.description(),
                request.currency(),
                Instant.now(clock),
                List.of()
        );
        final var created = ledgerRepository.create(ledger);
        log.info("Created ledger {} ({})", created.slug(), created.id());

        if (sources.isEmpty()) {
            return created;
        }
        // Accounts before envelopes: the envelope copy links accounts that exist by then.
        if (request.copyAccountsFrom() != null) {
            accountService.copyAccounts(userId, created.slug(), request.copyAccountsFrom());
        }
        if (request.copyInstrumentsFrom() != null) {
            instrumentService.copyInstruments(userId, created.slug(), request.copyInstrumentsFrom());
        }
        if (request.copyEnvelopesFrom() != null) {
            envelopeService.copyEnvelopes(userId, created.slug(), request.copyEnvelopesFrom());
        }
        // Reloaded so the response carries the copied account forest.
        return ledgerRepository.findBySlug(userId, created.slug()).orElseThrow();
    }

    @Override
    @Transactional
    public Ledger update(String userId, String slug, UpdateLedgerRequest request) {
        // Verify ledger exists
        ledgerRepository.findBySlug(userId, slug)
                .orElseThrow(() -> new LedgerNotFoundException(slug));

        final var updated = ledgerRepository.update(userId, slug, request.name(), request.description());
        log.info("Updated ledger {}", slug);
        return updated;
    }

    @Override
    @Transactional
    public void delete(String userId, String slug) {
        final var ledger = ledgerAccess.requireLedger(userId, slug);
        ledgerRepository.deleteAll(List.of(ledger.id()));
        log.info("Deleted ledger {}", slug);
    }

    @Override
    @Transactional
    public int transferAllOwnedBy(String fromUserId, String toUserId) {
        final var ledgers = ledgerRepository.findRefsByUser(fromUserId);
        for (var ledger : ledgers) {
            final var slug = slugService.uniqueSlug(ledger.slug(), s -> ledgerRepository.existsBySlug(toUserId, s));
            ledgerRepository.transfer(ledger.id(), fromUserId, toUserId, slug);
            log.info("Moved ledger {} to another user as {}", ledger.slug(), slug);
        }
        return ledgers.size();
    }

    @Override
    @Transactional
    public int deleteAllOwnedBy(String userId) {
        final var ledgerIds = ledgerRepository.findIdsByUser(userId);
        ledgerRepository.deleteAll(ledgerIds);
        return ledgerIds.size();
    }
}
