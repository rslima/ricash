package com.rslima.ricash.ledgers.exchangerates;

import com.rslima.ricash.ledgers.exchangerates.ProviderLookupBudget.Grant;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class ProviderLookupBudgetTest {

    /** A clock the test moves forward; the budget reads it on every call. */
    private static final class MovableClock extends Clock {
        private Instant now;

        MovableClock(Instant now) {
            this.now = now;
        }

        void set(Instant instant) {
            now = instant;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private final MovableClock clock = new MovableClock(Instant.parse("2026-12-10T10:00:00Z"));

    @Test
    void eachUserHasTheirOwnDailyLimit() {
        var budget = new ProviderLookupBudget(clock, 2, 100);

        assertThat(budget.tryAcquire("alice")).isEqualTo(Grant.GRANTED);
        assertThat(budget.tryAcquire("alice")).isEqualTo(Grant.GRANTED);
        assertThat(budget.tryAcquire("alice")).isEqualTo(Grant.USER_LIMIT);
        assertThat(budget.tryAcquire("bob")).isEqualTo(Grant.GRANTED);
    }

    @Test
    void theTotalLimitStopsEveryone() {
        var budget = new ProviderLookupBudget(clock, 2, 3);

        assertThat(budget.tryAcquire("alice")).isEqualTo(Grant.GRANTED);
        assertThat(budget.tryAcquire("alice")).isEqualTo(Grant.GRANTED);
        assertThat(budget.tryAcquire("bob")).isEqualTo(Grant.GRANTED);
        assertThat(budget.tryAcquire("carol")).isEqualTo(Grant.TOTAL_LIMIT);
        // A user over their own limit hears about that one first.
        assertThat(budget.tryAcquire("alice")).isEqualTo(Grant.USER_LIMIT);
    }

    @Test
    void aRefusedLookupSpendsNothing() {
        var budget = new ProviderLookupBudget(clock, 1, 2);

        assertThat(budget.tryAcquire("alice")).isEqualTo(Grant.GRANTED);
        for (int i = 0; i < 5; i++) {
            assertThat(budget.tryAcquire("alice")).isEqualTo(Grant.USER_LIMIT);
        }
        assertThat(budget.tryAcquire("bob")).isEqualTo(Grant.GRANTED);
    }

    @Test
    void theCountsStartOverTheNextDay() {
        var budget = new ProviderLookupBudget(clock, 1, 1);
        assertThat(budget.tryAcquire("alice")).isEqualTo(Grant.GRANTED);
        assertThat(budget.tryAcquire("bob")).isEqualTo(Grant.TOTAL_LIMIT);

        clock.set(Instant.parse("2026-12-10T23:59:59Z"));
        assertThat(budget.tryAcquire("alice")).isEqualTo(Grant.USER_LIMIT);

        clock.set(Instant.parse("2026-12-11T00:00:00Z"));
        assertThat(budget.tryAcquire("alice")).isEqualTo(Grant.GRANTED);
        assertThat(budget.tryAcquire("bob")).isEqualTo(Grant.TOTAL_LIMIT);
    }

    @Test
    void zeroLimitsTurnUsersLookupsOff() {
        assertThat(new ProviderLookupBudget(clock, 0, 100).tryAcquire("alice")).isEqualTo(Grant.USER_LIMIT);
        assertThat(new ProviderLookupBudget(clock, 100, 0).tryAcquire("alice")).isEqualTo(Grant.TOTAL_LIMIT);
    }
}
