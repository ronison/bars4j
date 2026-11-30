package org.bars4j.format;

import org.bars4j.encode.api.BarcodeException;
import org.bars4j.encode.api.InvalidSymbolException;

import java.util.Locale;
import java.util.Objects;

/**
 * The external check-digit strategy of a linear format: how the check value is computed and where
 * it is placed. Used together with {@link LinearBarcodeFormat#withFixedLength(Integer)} and
 * {@link LinearBarcodeFormat#withCheckDigitSpec(CheckDigitSpec)} to configure business-specific
 * symbol layouts (e.g. the FEBRABAN boleto barcode) without dedicated format ids.
 *
 * <p>Three shapes cover the linear symbologies shipped with the library:
 *
 * <ul>
 *   <li>{@link #NONE} — no external check value (Code 39, Codabar, EAN-5, ...)</li>
 *   <li>{@link #gs1Mod10()} / {@link #mod10Right()} / {@link #mod10Left()} — a digit appended at
 *       the end (Interleaved 2 of 5, 2-of-5 family, Code 11, MSI, EAN/UPC)</li>
 *   <li>{@link #positionalMod11(int)} — a modulo-11 digit living <em>inside</em> the number at a
 *       fixed position (the FEBRABAN boleto general DV at position 5)</li>
 * </ul>
 */
public final class CheckDigitSpec {

    /** No external check value: {@link #compute} returns an empty string. */
    public static final CheckDigitSpec NONE = new CheckDigitSpec(Kind.NONE, 0, false, 0);

    /** Weights are anchored to the right of the payload (GS1/GTIN, Interleaved 2 of 5). */
    public static final int ANCHOR_RIGHT = 0;
    /** Weights are anchored to the left of the payload. */
    public static final int ANCHOR_LEFT = 1;

    private enum Kind { NONE, MOD10, MOD11_POSITIONAL }

    private final Kind kind;
    private final int position;
    private final boolean anchorRight;
    private final int minPayload;

    private CheckDigitSpec(Kind kind, int position, boolean anchorRight, int minPayload) {
        this.kind = kind;
        this.position = position;
        this.anchorRight = anchorRight;
        this.minPayload = minPayload;
    }

    /**
     * A mod-10 digit appended at the end, weights anchored to the right (the GS1/GTIN shape used
     * by Interleaved 2 of 5 and the 2-of-5 family; the rightmost data digit gets weight 3).
     */
    public static CheckDigitSpec gs1Mod10() {
        return new CheckDigitSpec(Kind.MOD10, 0, true, 1);
    }

    /** A mod-10 digit appended at the end with the weights anchored to the right. */
    public static CheckDigitSpec mod10Right() {
        return gs1Mod10();
    }

    /** A mod-10 digit appended at the end with the weights anchored to the left. */
    public static CheckDigitSpec mod10Left() {
        return new CheckDigitSpec(Kind.MOD10, 0, false, 1);
    }

    /**
     * A mod-10 digit appended at the end; the caller picks the weight anchoring
     * ({@link #ANCHOR_RIGHT} or {@link #ANCHOR_LEFT}).
     */
    public static CheckDigitSpec mod10(int anchor) {
        if (anchor != ANCHOR_RIGHT && anchor != ANCHOR_LEFT) {
            throw new IllegalArgumentException("anchor must be ANCHOR_RIGHT or ANCHOR_LEFT");
        }
        return new CheckDigitSpec(Kind.MOD10, 0, anchor == ANCHOR_RIGHT, 1);
    }

    /**
     * A modulo-11 digit (weights 2-9 cycling from the anchor side; the result is 1 for remainders
     * 0, 1 or 10) living <em>inside</em> the code at the given 1-based position. The digit itself
     * is excluded from its own calculation.
     *
     * @param position 1-based position of the digit in the complete code (1 = first digit)
     */
    public static CheckDigitSpec positionalMod11(int position) {
        if (position < 1) {
            throw new IllegalArgumentException("position must be >= 1");
        }
        return new CheckDigitSpec(Kind.MOD11_POSITIONAL, position, true, position);
    }

    /** True when this spec places an external check value. */
    public boolean present() {
        return kind != Kind.NONE;
    }

    /** True when the check digit lives inside the code at a fixed position (not appended). */
    public boolean positional() {
        return kind == Kind.MOD11_POSITIONAL;
    }

    /** The 1-based position of a positional check digit ({@code -1} when appended or absent). */
    public int position() {
        return positional() ? position : -1;
    }

    /** The minimum payload length the computation requires (0 for {@link #NONE}). */
    public int minPayloadLength() {
        return minPayload;
    }

    /**
     * Computes the check value over the given payload (a positional digit's own slot excluded).
     *
     * @throws InvalidSymbolException when the payload is too short for this spec
     */
    public String compute(String payload) throws BarcodeException {
        if (kind != Kind.NONE) {
            requireDigits(payload);
        }
        switch (kind) {
            case NONE:
                return "";
            case MOD10:
                return mod10(payload, anchorRight);
            case MOD11_POSITIONAL:
                if (payload.length() < minPayload) {
                    throw new InvalidSymbolException("Check-digit payload too short ("
                            + payload.length() + " digits, " + minPayload + " required).");
                }
                return String.valueOf(mod11(payload));
            default:
                throw new IllegalStateException();
        }
    }

    /**
     * The complete code for the given payload: the payload with the check value applied.
     *
     * @throws InvalidSymbolException when the payload is too short for this spec
     */
    public String apply(String payload) throws BarcodeException {
        if (kind == Kind.MOD11_POSITIONAL) {
            String dv = compute(payload);
            return payload.substring(0, position - 1) + dv + payload.substring(position - 1);
        }
        return payload + compute(payload);
    }

    /** Rejects null or non-numeric payloads (the arithmetic would otherwise produce garbage). */
    private static void requireDigits(String payload) throws InvalidSymbolException {
        if (payload == null) {
            throw new InvalidSymbolException("Check-digit payload must not be null.");
        }
        for (int i = 0; i < payload.length(); i++) {
            char c = payload.charAt(i);
            if (c < '0' || c > '9') {
                throw new InvalidSymbolException("Check-digit payload must be numeric (found '" + c
                        + "' at position " + (i + 1) + ").");
            }
        }
    }

    /** The value of a positional check digit over the complete code without it. */
    private int mod11(String payload) {
        int total = 0;
        int weight = 2;
        for (int i = payload.length() - 1; i >= 0; i--) {
            total += (payload.charAt(i) - '0') * weight;
            weight = weight == 9 ? 2 : weight + 1;
        }
        int dv = 11 - (total % 11);
        if (dv == 0 || dv == 10 || dv == 11) {
            dv = 1;
        }
        return dv;
    }

    /** Mod-10 with the weights anchored to the given side. */
    private static String mod10(String payload, boolean anchorRight) throws InvalidSymbolException {
        if (payload.isEmpty()) {
            throw new InvalidSymbolException("Check-digit payload must not be empty.");
        }
        int sum = 0;
        int length = payload.length();
        for (int charPos = 0; charPos < length; charPos++) {
            int digit = payload.charAt(charPos) - '0';
            boolean weighted = anchorRight ? (length - charPos) % 2 == 1 : (charPos + 1) % 2 == 1;
            sum += digit * (weighted ? 3 : 1);
        }
        int result = sum % 10;
        return result == 0 ? "0" : String.valueOf(10 - result);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof CheckDigitSpec that)) {
            return false;
        }
        return kind == that.kind && position == that.position && anchorRight == that.anchorRight;
    }

    @Override
    public int hashCode() {
        return Objects.hash(kind, position, anchorRight);
    }

    @Override
    public String toString() {
        switch (kind) {
            case NONE:
                return "NONE";
            case MOD10:
                return "MOD10(" + (anchorRight ? "right" : "left") + ")";
            case MOD11_POSITIONAL:
                return String.format(Locale.ROOT, "MOD11@%d(weights 2-9)", position);
            default:
                return kind.name();
        }
    }
}
