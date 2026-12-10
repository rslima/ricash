package com.rslima.ricash.ledgers.envelopes;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class EnvelopeBalanceResource {
    private String envelopeId;
    private String currency;
    private int periodYear;
    private int periodMonth;
    private BigDecimal rollover;
    private BigDecimal allocated;
    private BigDecimal spent;
    private BigDecimal available;
}
