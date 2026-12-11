package com.rslima.ricash.ledgers.instruments;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class IsinValidatorTest {

    private final IsinValidator validator = new IsinValidator();

    @ParameterizedTest
    @ValueSource(strings = {
            "US0378331005", // Apple
            "BRPETRACNPR6", // Petrobras PN
            "IE00B4L5Y983", // iShares Core MSCI World
            "US02079K3059", // Alphabet: a letter among the nine
            "DE0005140008", // Deutsche Bank
            " us0378331005 " // normalized by the service
    })
    void acceptsIsinsWithTheirCheckDigit(String isin) {
        assertThat(validator.isValid(isin, null)).isTrue();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void acceptsNoIsin(String isin) {
        assertThat(validator.isValid(isin, null)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "US0378331006", // check digit off by one
            "US0378331050", // two characters swapped
            "ISIN000000A1", // the right shape, a made-up check digit
            "U10378331005", // country code with a digit
            "US037833100X", // letter as the check digit
            "US037833100",  // 11 characters
            "US03783310055", // 13 characters
            "US-378331005",
            "PETR4"
    })
    void refusesTextThatIsNotAnIsin(String isin) {
        assertThat(validator.isValid(isin, null)).isFalse();
    }
}
