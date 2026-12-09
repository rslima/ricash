package com.rslima.ricash.ledgers.accounts;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CopyAccountsRequest(
        @NotBlank(message = "Source ledger is required")
        @Size(max = 255, message = "Source ledger must be at most 255 characters")
        String sourceLedgerSlug
) {
}
