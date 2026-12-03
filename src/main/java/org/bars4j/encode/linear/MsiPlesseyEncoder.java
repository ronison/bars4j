package org.bars4j.encode.linear;

import org.bars4j.encode.api.InvalidSymbolException;
import org.bars4j.encode.api.LinearEncoder;
import org.bars4j.format.BitSemantics;
import org.bars4j.symbol.LinearSymbol;

/**
 * Native MSI/Plessey encoder.
 */
public final class MsiPlesseyEncoder implements LinearEncoder {

    private static final String[] CODES_WIDTH = {
            "100100100100", "100100100110", "100100110100", "100100110110", "100110100100",
            "100110100110", "100110110100", "100110110110", "110100100100", "110100100110"
    };

    private static final String START_CHAR = "110";
    private static final String STOP_CHAR = "1001";

    @Override
    public LinearSymbol encode(String text) throws InvalidSymbolException {
        if (text == null || text.length() < 1) {
            throw new InvalidSymbolException("[MSIPlessey] Invalid text length (" + (text == null ? "null" : text.length()) + ").");
        }
        // Explicit ASCII '0'..'9' check before the loop: Character.isDigit would also accept
        // wide Unicode digits, and relying on charToInt's negative lookup + the codes-array
        // access to fail incidentally (via the former catch-all) is not a validation.
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < '0' || c > '9') {
                throw new InvalidSymbolException("[MSIPlessey] Only numbers supported.");
            }
        }
        StringBuilder bits = new StringBuilder();
        bits.append(START_CHAR);
        for (int i = 0; i < text.length(); i++) {
            bits.append(CODES_WIDTH[charToInt(text.charAt(i))]);
        }
        bits.append(STOP_CHAR);
        return LinearBits.symbol(bits.toString(), BitSemantics.MODULE_DARK);
    }

    @Override
    public String computeCheckSum(String text) throws InvalidSymbolException {
        if (text.length() < 1) {
            throw new InvalidSymbolException("[MSIPlessey] Invalid text length (" + text.length() + ").");
        }
        for (int i = 0; i < text.length(); i++) {
            if (!Character.isDigit(text.charAt(i))) {
                throw new InvalidSymbolException("[MSIPlessey] Only numbers supported.");
            }
        }
        StringBuilder newNumber = new StringBuilder();
        StringBuilder numTotal = new StringBuilder();
        for (int i = text.length() - 1; i >= 0; i -= 2) {
            newNumber.insert(0, text.charAt(i));
            if (i > 0) {
                numTotal.append(text.charAt(i - 1));
            }
        }
        numTotal.append(doubleDigits(newNumber.toString()));

        int sum = 0;
        String num = numTotal.toString();
        for (int i = 0; i < num.length(); i++) {
            sum += charToInt(num.charAt(i));
        }

        return Integer.toString(10 - (sum % 10 == 0 ? 10 : sum % 10));
    }

    /**
     * Doubles a decimal digit string, returning the result as a digit string. Implemented without
     * {@code Integer.parseInt} so that arbitrarily long inputs cannot overflow.
     */
    private static String doubleDigits(String digits) {
        StringBuilder doubled = new StringBuilder(digits.length() + 1);
        int carry = 0;
        for (int i = digits.length() - 1; i >= 0; i--) {
            int value = (digits.charAt(i) - '0') * 2 + carry;
            doubled.append((char) ('0' + value % 10));
            carry = value / 10;
        }
        if (carry > 0) {
            doubled.append((char) ('0' + carry));
        }
        return doubled.reverse().toString();
    }

    private static int charToInt(char val) {
        return val - '0';
    }
}
