package com.rslima.ricash.ledgers.exchangerates;

/**
 * Outcome of re-fetching every stored provider rate.
 *
 * @param pairs the currency pairs re-fetched (one provider request each, two
 *        when only the inverse pair has data)
 * @param changed stored rates overwritten with a different value
 * @param unchanged stored rates the provider confirmed, or that became MANUAL
 *        while the re-fetch ran
 * @param unavailable stored rates the provider had no close for (e.g. older
 *        than the plan's history); left as they were
 */
public record StoredRatesRefetch(int pairs, int changed, int unchanged, int unavailable) {
}
