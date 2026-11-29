package org.bars4j.encode.linear;

import org.bars4j.encode.api.InvalidSymbolException;
import org.bars4j.encode.api.LinearEncoder;
import org.bars4j.format.BitSemantics;
import org.bars4j.symbol.LinearSymbol;

/**
 * Native FEBRABAN boleto encoder: an Interleaved 2 of 5 symbol of exactly 44 numeric digits,
 * with no I2of5 check digit. The barcode's own general check digit (the FEBRABAN DV, modulo 11
 * over the 43 digits other than position 5) lives inside the number at position 5.
 *
 * <p>The {@link #computeCheckSum} returned value is the FEBRABAN general DV computed over a
 * 43-digit payload; {@link #completeLength()} is 44, so a 44-digit input is kept verbatim and a
 * 43-digit payload gets the DV appended at position 5.
 */
public final class BoletoEncoder implements LinearEncoder {

    /** Barcode length: 44 digits including the general DV at position 5. */
    private static final int COMPLETE_LENGTH = 44;

    private final Interleaved2of5Encoder i2of5 = new Interleaved2of5Encoder();

    @Override
    public LinearSymbol encode(String text) throws InvalidSymbolException {
        if (text == null || text.length() != COMPLETE_LENGTH) {
            throw new InvalidSymbolException("[BOLETO] Invalid text length ("
                    + (text == null ? "null" : text.length()) + "): exactly " + COMPLETE_LENGTH
                    + " digits are required.");
        }
        for (int i = 0; i < text.length(); i++) {
            if (!Character.isDigit(text.charAt(i))) {
                throw new InvalidSymbolException("[BOLETO] Only numbers are supported.");
            }
        }
        // The general DV lives at position 5 (index 4) and is excluded from its own calculation:
        // recompute it over the other 43 digits and reject a mismatch (the format facade keeps a
        // complete code verbatim, so this is the only place the digit gets validated).
        String payload43 = text.substring(0, 4) + text.substring(5);
        if (text.charAt(4) - '0' != generalDv(payload43)) {
            throw new InvalidSymbolException("[BOLETO] Invalid general check digit (DV) at position 5: expected "
                    + generalDv(payload43) + " but was " + text.charAt(4) + ".");
        }
        return i2of5.encode(text);
    }

    /**
     * The FEBRABAN general DV (modulo 11, weights 2-9 right to left; the result is 1 for remainders
     * 0, 1 or 10) over a 43-digit payload (the 44-digit code without position 5).
     */
    @Override
    public String computeCheckSum(String text) throws InvalidSymbolException {
        if (text == null || text.length() != COMPLETE_LENGTH - 1) {
            throw new InvalidSymbolException("[BOLETO] Invalid payload length ("
                    + (text == null ? "null" : text.length()) + "): exactly " + (COMPLETE_LENGTH - 1)
                    + " digits are required.");
        }
        for (int i = 0; i < text.length(); i++) {
            if (!Character.isDigit(text.charAt(i))) {
                throw new InvalidSymbolException("[BOLETO] Only numbers are supported.");
            }
        }
        return String.valueOf(generalDv(text));
    }

    @Override
    public int completeLength() {
        return COMPLETE_LENGTH;
    }

    /**
     * The complete 44-digit code for a 43-digit payload: the payload with the FEBRABAN general DV
     * inserted at position 5 (the DV's own position is excluded from its calculation).
     */
    @Override
    public String applyCheckDigit(String text) throws InvalidSymbolException {
        String dv = computeCheckSum(text);
        return text.substring(0, 4) + dv + text.substring(4);
    }

    /** The FEBRABAN general DV of the 43-digit payload. */
    static int generalDv(String payload43) {
        int total = 0;
        int weight = 2;
        for (int i = payload43.length() - 1; i >= 0; i--) {
            total += (payload43.charAt(i) - '0') * weight;
            weight = weight == 9 ? 2 : weight + 1;
        }
        int dv = 11 - (total % 11);
        if (dv == 0 || dv == 10 || dv == 11) {
            dv = 1;
        }
        return dv;
    }
}
