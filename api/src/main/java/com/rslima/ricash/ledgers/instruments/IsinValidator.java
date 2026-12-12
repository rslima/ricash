package com.rslima.ricash.ledgers.instruments;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Checks {@link Isin}: the shape, then the check digit. The check digit is the
 * Luhn digit of the other eleven characters with each letter replaced by its
 * two-digit value (A = 10 ... Z = 35).
 */
public class IsinValidator implements ConstraintValidator<Isin, String> {

    private static final Pattern SHAPE = Pattern.compile("[A-Z]{2}[A-Z0-9]{9}[0-9]");

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null || value.isBlank()) {
            return true;
        }
        final String isin = value.strip().toUpperCase(Locale.ROOT);
        return SHAPE.matcher(isin).matches() && luhnValid(digitsOf(isin));
    }

    private static String digitsOf(String isin) {
        final var digits = new StringBuilder(24);
        for (int i = 0; i < isin.length(); i++) {
            digits.append(Character.digit(isin.charAt(i), Character.MAX_RADIX));
        }
        return digits.toString();
    }

    private static boolean luhnValid(String digits) {
        int sum = 0;
        boolean doubled = false;
        for (int i = digits.length() - 1; i >= 0; i--) {
            int digit = digits.charAt(i) - '0';
            if (doubled) {
                digit *= 2;
                if (digit > 9) {
                    digit -= 9;
                }
            }
            sum += digit;
            doubled = !doubled;
        }
        return sum % 10 == 0;
    }
}
