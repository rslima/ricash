package com.rslima.ricash.ledgers;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body of the {@code POST .../copy} endpoints for accounts, envelopes and instruments. */
public record CopyFromLedgerRequest(
        @NotBlank(message = "Source ledger is required")
        @Size(max = 255, message = "Source ledger must be at most 255 characters")
        String sourceLedgerSlug
) {
}
