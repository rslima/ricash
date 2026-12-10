package com.rslima.ricash.ledgers.transactions;

import com.rslima.ricash.ledgers.MonetaryAmount;

import java.math.BigDecimal;

/**
 * Represents an entry in a transaction (debit or credit).
 * Supports multi-currency transactions through optional convertedAmount field.
 * Supports investment tracking through optional instrumentId and quantity fields.
 * Supports envelope budgeting through optional envelopeId field.
 *
 * @param accountId the account this entry affects
 * @param type DEBIT or CREDIT
 * @param amount the original amount in the transaction currency
 * @param convertedAmount optional converted amount when currency differs from account currency
 * @param accountName the name of the account (for display purposes)
 * @param instrumentId optional instrument ID for investment transactions
 * @param quantity optional quantity for investment transactions
 * @param instrumentSymbol optional instrument symbol for display purposes
 * @param envelopeId optional envelope ID for budget tracking
 * @param envelopeAmount the entry's amount in its envelope's currency, set only
 *                       when neither {@code amount} nor {@code convertedAmount}
 *                       is in that currency (V18, credits too since V19);
 *                       written, never read back
 */
public record TransactionEntry(
    String accountId,
    TransactionEntryType type,
    MonetaryAmount amount,
    MonetaryAmount convertedAmount,
    String accountName,
    String instrumentId,
    BigDecimal quantity,
    String instrumentSymbol,
    String envelopeId,
    BigDecimal envelopeAmount
) {
    /**
     * An entry as read back: the envelope amount only matters to the summary trigger.
     */
    public TransactionEntry(
            String accountId,
            TransactionEntryType type,
            MonetaryAmount amount,
            MonetaryAmount convertedAmount,
            String accountName,
            String instrumentId,
            BigDecimal quantity,
            String instrumentSymbol,
            String envelopeId
    ) {
        this(accountId, type, amount, convertedAmount, accountName, instrumentId, quantity, instrumentSymbol,
                envelopeId, null);
    }

    /**
     * Constructor for backward compatibility without instrument and envelope fields.
     */
    public TransactionEntry(
            String accountId,
            TransactionEntryType type,
            MonetaryAmount amount,
            MonetaryAmount convertedAmount,
            String accountName
    ) {
        this(accountId, type, amount, convertedAmount, accountName, null, null, null, null, null);
    }

    /**
     * Constructor for backward compatibility without envelope field.
     */
    public TransactionEntry(
            String accountId,
            TransactionEntryType type,
            MonetaryAmount amount,
            MonetaryAmount convertedAmount,
            String accountName,
            String instrumentId,
            BigDecimal quantity,
            String instrumentSymbol
    ) {
        this(accountId, type, amount, convertedAmount, accountName, instrumentId, quantity, instrumentSymbol, null,
                null);
    }
}
