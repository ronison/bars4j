package org.bars4j.encode.linear;


import org.bars4j.encode.api.InvalidSymbolException;
import org.bars4j.encode.api.LinearEncoder;
import org.bars4j.format.BitSemantics;
import org.bars4j.symbol.LinearSymbol;

/**
 * Native Codabar encoder (default start 'A', stop 'B' when the text does not supply its own
 * start/stop characters).
 *
 * <p>A, B, C and D are the Codabar start/stop characters: when the first and last characters of
 * the text are both in {@code [ABCD]} (case-insensitive) they are used as the start and stop; any
 * other text is wrapped in the historical {@code A...B} default.
 */
public final class CodabarEncoder implements LinearEncoder {

    private static final String[] CODES_WIDTH = {
            "0000011", "0000110", "0001001", "1100000", "0010010",
            "1000010", "0100001", "0100100", "0110000", "1001000",
            "0001100", "0011000", "1000101", "1010001", "1010100",
            "0011111", "0011010", "0101001", "0001011", "0001110"
    };

    private static final String INTER_CHAR = "0";
    private static final int START_CHAR_A = 16;
    private static final int STOP_CHAR_B = 17;

    @Override
    public LinearSymbol encode(String text) throws InvalidSymbolException {
        if (text == null || text.length() < 1) {
            throw new InvalidSymbolException("[Codabar] Invalid text length (" + (text == null ? "null" : text.length()) + ").");
        }
        int start = START_CHAR_A;
        int stop = STOP_CHAR_B;
        String payload = text;
        if (suppliesStartAndStop(text)) {
            // The first and last characters are the start/stop: they are not part of the payload.
            start = startStopIndex(text.charAt(0));
            stop = startStopIndex(text.charAt(text.length() - 1));
            payload = text.substring(1, text.length() - 1);
            if (payload.isEmpty()) {
                throw new InvalidSymbolException("[Codabar] Invalid text length (" + text.length()
                        + "): start/stop characters need a payload between them.");
            }
        }
        StringBuilder bits = new StringBuilder();
        bits.append(CODES_WIDTH[start]);
        for (int i = 0; i < payload.length(); i++) {
            bits.append(INTER_CHAR);
            bits.append(CODES_WIDTH[getCharIndex(payload.charAt(i))]);
        }
        bits.append(INTER_CHAR);
        bits.append(CODES_WIDTH[stop]);
        return LinearBits.symbol(bits.toString(), BitSemantics.WIDE_NARROW_ALTERNATING);
    }

    /** True when the first and last characters are both Codabar start/stop characters. */
    private static boolean suppliesStartAndStop(String text) {
        return text.length() >= 2 && isStartStop(text.charAt(0)) && isStartStop(text.charAt(text.length() - 1));
    }

    private static boolean isStartStop(char c) {
        char upper = Character.toUpperCase(c);
        return upper == 'A' || upper == 'B' || upper == 'C' || upper == 'D';
    }

    private static int startStopIndex(char c) {
        return 16 + Character.toUpperCase(c) - 'A';
    }

    @Override
    public String computeCheckSum(String text) {
        return "";
    }

    private int getCharIndex(char c) throws InvalidSymbolException {
        if (c >= '0' && c <= '9') {
            return c - 48;
        } else if (c == '-') {
            return 10;
        } else if (c == '$') {
            return 11;
        } else if (c == ':') {
            return 12;
        } else if (c == '/') {
            return 13;
        } else if (c == '.') {
            return 14;
        } else if (c == '+') {
            return 15;
        }
        throw new InvalidSymbolException("[Codabar] The text contains unsupported chars (" + c + ").");
    }
}

