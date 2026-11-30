package org.bars4j.format;

import org.bars4j.encode.api.BarcodeException;
import org.bars4j.encode.api.InvalidSymbolException;

import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * The external check-digit strategy of a linear format: how the check value is computed and where
 * it is placed. Used together with {@link LinearBarcodeFormat#withFixedLength(Integer)} and
 * {@link LinearBarcodeFormat#withCheckDigitSpec(CheckDigitSpec)} to configure business-specific
 * symbol layouts (e.g. the FEBRABAN boleto and arrecadação barcodes) without dedicated format ids.
 *
 * <p>A spec is immutable data (it has value equality) built from a few generic parameters:
 *
 * <ul>
 *   <li>{@link #modulo(int)} — a weighted modulo digit. {@link #weights(int...)} sets the weights
 *       (cycled from the anchor side, the right by default), {@link #sumProductDigits(boolean)}
 *       adds the digits of each product (Luhn style), {@link #mapResult(int, int)} maps the raw
 *       result {@code modulus - sum % modulus} to the final digit (by default values of 10 or more
 *       become 0) and {@link #at(int)} places the digit inside the code at a 1-based position
 *       (appended at the end by default).</li>
 *   <li>{@link #byDigit(int)} — picks one of several specs from the digit at a given position,
 *       e.g. the FEBRABAN value identifier.</li>
 * </ul>
 *
 * <p>The historical shapes are presets of the generic builder: {@link #gs1Mod10()},
 * {@link #mod10Left()} and {@link #positionalMod11(int)}.
 *
 * <pre>{@code
 * // FEBRABAN arrecadação (concessionárias e tributos): the 3rd digit selects the rule and the
 * // general DV sits at position 4.
 * CheckDigitSpec arrecadacao = CheckDigitSpec.byDigit(3)
 *         .when("67", CheckDigitSpec.modulo(10).weights(2, 1).sumProductDigits(true).at(4))
 *         .when("89", CheckDigitSpec.modulo(11).weights(2, 3, 4, 5, 6, 7, 8, 9).at(4));
 * }</pre>
 */
public final class CheckDigitSpec {

    /** No external check value: {@link #compute} returns an empty string. */
    public static final CheckDigitSpec NONE = new CheckDigitSpec(Kind.NONE, 0, new int[0], true, false,
            new int[0], 0, 0, Collections.emptyMap());

    /** Weights are anchored to the right of the payload (GS1/GTIN, Interleaved 2 of 5). */
    public static final int ANCHOR_RIGHT = 0;
    /** Weights are anchored to the left of the payload. */
    public static final int ANCHOR_LEFT = 1;

    private enum Kind { NONE, MODULO, BY_DIGIT }

    private final Kind kind;
    private final int modulus;
    private final int[] weights;
    private final boolean anchorRight;
    private final boolean sumProductDigits;
    /** Final digit for each raw result 0..modulus. */
    private final int[] resultMap;
    /** 1-based position of the digit in the complete code; 0 = appended at the end. */
    private final int position;
    /** 1-based position of the selecting digit (BY_DIGIT only). */
    private final int selector;
    private final Map<Character, CheckDigitSpec> branches;

    private CheckDigitSpec(Kind kind, int modulus, int[] weights, boolean anchorRight,
                           boolean sumProductDigits, int[] resultMap, int position, int selector,
                           Map<Character, CheckDigitSpec> branches) {
        this.kind = kind;
        this.modulus = modulus;
        this.weights = weights;
        this.anchorRight = anchorRight;
        this.sumProductDigits = sumProductDigits;
        this.resultMap = resultMap;
        this.position = position;
        this.selector = selector;
        this.branches = branches;
    }

    // --- generic builder --------------------------------------------------------------------------

    /**
     * A weighted modulo check digit, appended at the end, with weight 1, no product-digit sum and
     * the default result mapping (raw results of 10 or more become 0). Configure it with
     * {@link #weights}, {@link #anchor}, {@link #sumProductDigits}, {@link #mapResult} and
     * {@link #at}.
     *
     * @param modulus the modulus, between 2 and 97
     */
    public static CheckDigitSpec modulo(int modulus) {
        if (modulus < 2 || modulus > 97) {
            throw new IllegalArgumentException("modulus must be between 2 and 97: " + modulus);
        }
        return new CheckDigitSpec(Kind.MODULO, modulus, new int[]{1}, true, false,
                defaultResultMap(modulus), 0, 0, Collections.emptyMap());
    }

    /** The weights, cycled from the anchor side (the rightmost digit by default). */
    public CheckDigitSpec weights(int... weights) {
        requireModulo("weights");
        if (weights == null || weights.length == 0) {
            throw new IllegalArgumentException("At least one weight is required");
        }
        for (int w : weights) {
            if (w < 0) {
                throw new IllegalArgumentException("Weights must not be negative: " + w);
            }
        }
        return new CheckDigitSpec(kind, modulus, weights.clone(), anchorRight, sumProductDigits,
                resultMap, position, selector, branches);
    }

    /** Which end of the payload the first weight applies to: {@link #ANCHOR_RIGHT} or {@link #ANCHOR_LEFT}. */
    public CheckDigitSpec anchor(int anchor) {
        requireModulo("anchor");
        if (anchor != ANCHOR_RIGHT && anchor != ANCHOR_LEFT) {
            throw new IllegalArgumentException("anchor must be ANCHOR_RIGHT or ANCHOR_LEFT");
        }
        return new CheckDigitSpec(kind, modulus, weights, anchor == ANCHOR_RIGHT, sumProductDigits,
                resultMap, position, selector, branches);
    }

    /** Whether each weighted product is reduced to the sum of its digits (e.g. 14 counts as 5). */
    public CheckDigitSpec sumProductDigits(boolean sumProductDigits) {
        requireModulo("sumProductDigits");
        return new CheckDigitSpec(kind, modulus, weights, anchorRight, sumProductDigits,
                resultMap, position, selector, branches);
    }

    /**
     * Maps a raw result ({@code modulus - sum % modulus}, between 1 and {@code modulus}) to the
     * final digit, e.g. {@code mapResult(10, 1).mapResult(11, 1)} for the boleto general DV.
     */
    public CheckDigitSpec mapResult(int raw, int digit) {
        requireModulo("mapResult");
        if (raw < 0 || raw > modulus) {
            throw new IllegalArgumentException("raw result must be between 0 and " + modulus + ": " + raw);
        }
        if (digit < 0 || digit > 9) {
            throw new IllegalArgumentException("digit must be between 0 and 9: " + digit);
        }
        int[] map = resultMap.clone();
        map[raw] = digit;
        return new CheckDigitSpec(kind, modulus, weights, anchorRight, sumProductDigits,
                map, position, selector, branches);
    }

    /**
     * Places the digit inside the complete code at the given 1-based position (the digit itself is
     * excluded from its own calculation).
     */
    public CheckDigitSpec at(int position) {
        requireModulo("at");
        if (position < 1) {
            throw new IllegalArgumentException("position must be >= 1");
        }
        return new CheckDigitSpec(kind, modulus, weights, anchorRight, sumProductDigits,
                resultMap, position, selector, branches);
    }

    /** Appends the digit at the end of the code (the default). */
    public CheckDigitSpec appended() {
        requireModulo("appended");
        return new CheckDigitSpec(kind, modulus, weights, anchorRight, sumProductDigits,
                resultMap, 0, selector, branches);
    }

    /**
     * A spec that picks one of several specs from the digit at the given 1-based position. Add the
     * alternatives with {@link #when(String, CheckDigitSpec)}; a digit without an alternative is
     * rejected when encoding.
     */
    public static CheckDigitSpec byDigit(int position) {
        if (position < 1) {
            throw new IllegalArgumentException("position must be >= 1");
        }
        return new CheckDigitSpec(Kind.BY_DIGIT, 0, new int[0], true, false, new int[0], 0, position,
                Collections.emptyMap());
    }

    /**
     * Adds the spec used when the selecting digit is one of {@code digits} (e.g. {@code "67"}). The
     * selecting digit must come before a positional check digit, so it reads the same in the
     * payload and in the complete code.
     */
    public CheckDigitSpec when(String digits, CheckDigitSpec spec) {
        if (kind != Kind.BY_DIGIT) {
            throw new IllegalStateException("when(...) applies to byDigit(...) specs only");
        }
        Objects.requireNonNull(spec, "spec");
        if (digits == null || digits.isEmpty()) {
            throw new IllegalArgumentException("At least one selecting digit is required");
        }
        if (spec.kind != Kind.MODULO) {
            throw new IllegalArgumentException("The alternative must be a modulo spec: " + spec);
        }
        if (spec.position != 0 && selector >= spec.position) {
            throw new IllegalArgumentException("The selecting digit (position " + selector
                    + ") must come before the check digit (position " + spec.position + ")");
        }
        Map<Character, CheckDigitSpec> map = new TreeMap<>(branches);
        for (char c : digits.toCharArray()) {
            if (c < '0' || c > '9') {
                throw new IllegalArgumentException("Selecting digits must be 0-9: " + c);
            }
            map.put(c, spec);
        }
        return new CheckDigitSpec(kind, modulus, weights, anchorRight, sumProductDigits, resultMap,
                position, selector, Collections.unmodifiableMap(map));
    }

    // --- presets ----------------------------------------------------------------------------------

    /**
     * A mod-10 digit appended at the end, weights anchored to the right (the GS1/GTIN shape used
     * by Interleaved 2 of 5 and the 2-of-5 family; the rightmost data digit gets weight 3).
     */
    public static CheckDigitSpec gs1Mod10() {
        return modulo(10).weights(3, 1);
    }

    /** A mod-10 digit appended at the end with the weights anchored to the right. */
    public static CheckDigitSpec mod10Right() {
        return gs1Mod10();
    }

    /** A mod-10 digit appended at the end with the weights anchored to the left. */
    public static CheckDigitSpec mod10Left() {
        return modulo(10).weights(3, 1).anchor(ANCHOR_LEFT);
    }

    /**
     * A mod-10 digit appended at the end; the caller picks the weight anchoring
     * ({@link #ANCHOR_RIGHT} or {@link #ANCHOR_LEFT}).
     */
    public static CheckDigitSpec mod10(int anchor) {
        return modulo(10).weights(3, 1).anchor(anchor);
    }

    /**
     * A modulo-11 digit (weights 2-9 cycling from the right; raw results 10 and 11 become 1, the
     * FEBRABAN boleto general DV) living <em>inside</em> the code at the given 1-based position.
     *
     * @param position 1-based position of the digit in the complete code (1 = first digit)
     */
    public static CheckDigitSpec positionalMod11(int position) {
        if (position < 1) {
            throw new IllegalArgumentException("position must be >= 1");
        }
        return modulo(11).weights(2, 3, 4, 5, 6, 7, 8, 9).mapResult(10, 1).mapResult(11, 1).at(position);
    }

    // --- queries ----------------------------------------------------------------------------------

    /** True when this spec places an external check value. */
    public boolean present() {
        return kind != Kind.NONE;
    }

    /**
     * True when the check digit lives inside the code at a fixed position (not appended). A
     * {@link #byDigit} spec is positional when all its alternatives share the same position.
     */
    public boolean positional() {
        return position() > 0;
    }

    /** The 1-based position of a positional check digit ({@code -1} when appended or absent). */
    public int position() {
        if (kind == Kind.MODULO) {
            return position > 0 ? position : -1;
        }
        if (kind == Kind.BY_DIGIT && !branches.isEmpty()) {
            int common = -2;
            for (CheckDigitSpec b : branches.values()) {
                int p = b.position();
                if (common != -2 && p != common) {
                    return -1;
                }
                common = p;
            }
            return common;
        }
        return -1;
    }

    /** The minimum payload length the computation requires (0 for {@link #NONE}). */
    public int minPayloadLength() {
        switch (kind) {
            case MODULO:
                return position > 0 ? position : 1;
            case BY_DIGIT:
                int min = selector;
                for (CheckDigitSpec b : branches.values()) {
                    min = Math.max(min, b.minPayloadLength());
                }
                return min;
            default:
                return 0;
        }
    }

    // --- computation ------------------------------------------------------------------------------

    /**
     * Computes the check value over the given payload (a positional digit's own slot excluded).
     *
     * @throws InvalidSymbolException when the payload is not numeric or too short for this spec
     */
    public String compute(String payload) throws BarcodeException {
        if (kind == Kind.NONE) {
            return "";
        }
        requireDigits(payload);
        if (payload.length() < minPayloadLength()) {
            throw new InvalidSymbolException("Check-digit payload too short ("
                    + payload.length() + " digits, " + minPayloadLength() + " required).");
        }
        if (kind == Kind.BY_DIGIT) {
            return select(payload).compute(payload);
        }
        return String.valueOf(moduloDigit(payload));
    }

    /**
     * The complete code for the given payload: the payload with the check value applied.
     *
     * @throws InvalidSymbolException when the payload is not numeric or too short for this spec
     */
    public String apply(String payload) throws BarcodeException {
        switch (kind) {
            case NONE:
                return payload;
            case BY_DIGIT:
                requireDigits(payload);
                if (payload.length() < minPayloadLength()) {
                    throw new InvalidSymbolException("Check-digit payload too short ("
                            + payload.length() + " digits, " + minPayloadLength() + " required).");
                }
                return select(payload).apply(payload);
            default:
                String dv = compute(payload);
                if (position > 0) {
                    return payload.substring(0, position - 1) + dv + payload.substring(position - 1);
                }
                return payload + dv;
        }
    }

    /**
     * Validates a complete code (payload plus check value) and throws when the check value does not
     * match.
     *
     * @throws InvalidSymbolException when the code is not numeric, too short or its digit is wrong
     */
    public void verify(String code) throws BarcodeException {
        switch (kind) {
            case NONE:
                return;
            case BY_DIGIT:
                requireDigits(code);
                if (code.length() < selector) {
                    throw new InvalidSymbolException("Code too short to select a check-digit rule.");
                }
                select(code).verify(code);
                return;
            default:
                requireDigits(code);
                if (code.length() < 2) {
                    throw new InvalidSymbolException("Code too short for check digit verification.");
                }
                int index = position > 0 ? position - 1 : code.length() - 1;
                if (index >= code.length()) {
                    throw new InvalidSymbolException("Check digit position " + position
                            + " is beyond the code length (" + code.length() + ").");
                }
                String without = code.substring(0, index) + code.substring(index + 1);
                String expected = compute(without);
                if (code.charAt(index) != expected.charAt(0)) {
                    throw new InvalidSymbolException("Invalid check digit"
                            + (position > 0 ? " at position " + position : "") + ": expected "
                            + expected + " but was " + code.charAt(index) + ".");
                }
        }
    }

    private CheckDigitSpec select(String text) throws InvalidSymbolException {
        char c = text.charAt(selector - 1);
        CheckDigitSpec spec = branches.get(c);
        if (spec == null) {
            throw new InvalidSymbolException("No check-digit rule for '" + c + "' at position "
                    + selector + " (configured: " + branches.keySet() + ").");
        }
        return spec;
    }

    private int moduloDigit(String payload) {
        int total = 0;
        int n = payload.length();
        for (int k = 0; k < n; k++) {
            int i = anchorRight ? n - 1 - k : k;
            int product = (payload.charAt(i) - '0') * weights[k % weights.length];
            total += sumProductDigits ? digitSum(product) : product;
        }
        return resultMap[modulus - (total % modulus)];
    }

    private static int digitSum(int value) {
        int sum = 0;
        while (value > 0) {
            sum += value % 10;
            value /= 10;
        }
        return sum;
    }

    private static int[] defaultResultMap(int modulus) {
        int[] map = new int[modulus + 1];
        for (int raw = 0; raw <= modulus; raw++) {
            map[raw] = raw >= 10 ? 0 : raw;
        }
        return map;
    }

    private void requireModulo(String method) {
        if (kind != Kind.MODULO) {
            throw new IllegalStateException(method + "(...) applies to modulo(...) specs only");
        }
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

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof CheckDigitSpec that)) {
            return false;
        }
        return kind == that.kind && modulus == that.modulus && anchorRight == that.anchorRight
                && sumProductDigits == that.sumProductDigits && position == that.position
                && selector == that.selector && Arrays.equals(weights, that.weights)
                && Arrays.equals(resultMap, that.resultMap) && branches.equals(that.branches);
    }

    @Override
    public int hashCode() {
        return Objects.hash(kind, modulus, anchorRight, sumProductDigits, position, selector,
                Arrays.hashCode(weights), Arrays.hashCode(resultMap), branches);
    }

    @Override
    public String toString() {
        switch (kind) {
            case NONE:
                return "NONE";
            case BY_DIGIT:
                return "BY_DIGIT@" + selector + branches;
            default:
                StringBuilder sb = new StringBuilder("MOD").append(modulus)
                        .append(position > 0 ? "@" + position : "")
                        .append("(weights ").append(Arrays.toString(weights))
                        .append(anchorRight ? " from right" : " from left");
                if (sumProductDigits) {
                    sb.append(", sum product digits");
                }
                int[] def = defaultResultMap(modulus);
                for (int raw = 0; raw <= modulus; raw++) {
                    if (resultMap[raw] != def[raw]) {
                        sb.append(", ").append(raw).append("->").append(resultMap[raw]);
                    }
                }
                return sb.append(')').toString();
        }
    }
}
