package com.rslima.ricash.ledgers.exchangerates;

import java.time.Clock;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

/**
 * How many exchange-rate lookups users may send to the provider in a day: a
 * conversion with no stored rate calls EODHD for whoever made it, and every
 * user, the daily sweeps included, shares one daily quota. Counts each user's
 * lookups and all of them together, per day of the given clock, in memory
 * (a restart starts the day's counts over). The sweeps and the admin fetches
 * do not go through it.
 */
public class ProviderLookupBudget {

    public enum Grant { GRANTED, USER_LIMIT, TOTAL_LIMIT }

    private final Clock clock;
    private final int perUserPerDay;
    private final int totalPerDay;

    private LocalDate day;
    private final Map<String, Integer> usedByUser = new HashMap<>();
    private int used;

    public ProviderLookupBudget(Clock clock, int perUserPerDay, int totalPerDay) {
        this.clock = clock;
        this.perUserPerDay = perUserPerDay;
        this.totalPerDay = totalPerDay;
    }

    /** Takes one lookup for the user from today's budget, unless a limit is reached. */
    public synchronized Grant tryAcquire(String userId) {
        LocalDate today = LocalDate.now(clock);
        if (!today.equals(day)) {
            day = today;
            usedByUser.clear();
            used = 0;
        }
        int usedByThisUser = usedByUser.getOrDefault(userId, 0);
        if (usedByThisUser >= perUserPerDay) {
            return Grant.USER_LIMIT;
        }
        if (used >= totalPerDay) {
            return Grant.TOTAL_LIMIT;
        }
        usedByUser.put(userId, usedByThisUser + 1);
        used++;
        return Grant.GRANTED;
    }
}
