package org.bars4j.encode.matrix.qr;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/**
 * Turns input text into a {@link QrSegment}, choosing the densest single data mode able to
 * represent the whole string.
 */
public final class QrSegmentEncoder {

    /** Characters of alphanumeric mode, listed in their 6-bit code order (ISO/IEC 18004). */
    public static final String ALPHANUMERIC_CHARSET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:";

    /** Two-byte encoding used for Kanji mode. */
    private static final Charset SHIFT_JIS = Charset.forName("Shift_JIS");

    /** Lower and upper Shift-JIS code ranges that Kanji mode can represent. */
    private static final int KANJI_SJIS_FIRST = 0x8140;
    private static final int KANJI_SJIS_FIRST_LAST = 0x9FFC;
    private static final int KANJI_SJIS_SECOND = 0xE040;
    private static final int KANJI_SJIS_SECOND_LAST = 0xEBBF;

    /** Reverse lookup for {@link #ALPHANUMERIC_CHARSET}; negative where the character is absent. */
    private static final int[] ALPHANUMERIC_CODE = new int[128];

    static {
        for (int i = 0; i < ALPHANUMERIC_CODE.length; i++) {
            ALPHANUMERIC_CODE[i] = -1;
        }
        for (int i = 0; i < ALPHANUMERIC_CHARSET.length(); i++) {
            ALPHANUMERIC_CODE[ALPHANUMERIC_CHARSET.charAt(i)] = i;
        }
    }

    private QrSegmentEncoder() {
    }

    public static QrSegment encode(String text, Charset charset) {
        if (isAllDigits(text)) {
            return numericSegment(text);
        }
        if (isAllKanji(text)) {
            return kanjiSegment(text);
        }
        if (isAllAlphanumeric(text)) {
            return alphanumericSegment(text);
        }
        return byteSegment(text, charset);
    }

    /** Charset used by byte mode when the caller does not choose one. */
    public static Charset defaultCharset() {
        return StandardCharsets.ISO_8859_1;
    }

    /**
     * Returns the ECI assignment number for the given byte-mode character set, or {@code null}
     * when the character set is the default (ISO-8859-1) and needs no announcement.
     *
     * @throws IllegalArgumentException if the character set has no ECI assignment
     */
    public static Integer eciDesignatorFor(Charset charset) {
        if (charset == null || StandardCharsets.ISO_8859_1.equals(charset)) {
            return null;
        }
        if (StandardCharsets.UTF_8.equals(charset)) {
            return 26;
        }
        if (StandardCharsets.US_ASCII.equals(charset)) {
            return 27;
        }
        if (StandardCharsets.UTF_16BE.equals(charset)) {
            return 25;
        }
        String name = charset.name().toUpperCase(Locale.ROOT);
        switch (name) {
            case "SHIFT_JIS":
            case "SJIS":
                return 20;
            case "WINDOWS-1250":
            case "CP1250":
                return 21;
            case "WINDOWS-1251":
            case "CP1251":
                return 22;
            case "WINDOWS-1252":
            case "CP1252":
                return 23;
            case "WINDOWS-1256":
            case "CP1256":
                return 24;
            case "BIG5":
                return 28;
            case "GB18030":
            case "GB2312":
            case "GBK":
                return 29;
            case "EUC-KR":
            case "EUCKR":
                return 30;
            default:
                throw new IllegalArgumentException("No ECI code for character set " + charset);
        }
    }

    private static boolean isAllDigits(String text) {
        if (text.isEmpty()) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            // ISO 18004 restricts numeric mode to ASCII 0-9; other Unicode digit characters
            // (e.g. fullwidth digits) must go through byte mode to round-trip correctly.
            if (text.charAt(i) < '0' || text.charAt(i) > '9') {
                return false;
            }
        }
        return true;
    }

    private static boolean isAllAlphanumeric(String text) {
        if (text.isEmpty()) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            if (alphanumericCode(text.charAt(i)) < 0) {
                return false;
            }
        }
        return true;
    }

    /** True when every character is a two-byte Shift-JIS value inside the Kanji ranges. */
    private static boolean isAllKanji(String text) {
        if (text.isEmpty()) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            if (!isKanjiValue(shiftJisValue(text.charAt(i)))) {
                return false;
            }
        }
        return true;
    }

    private static int alphanumericCode(char c) {
        return c < ALPHANUMERIC_CODE.length ? ALPHANUMERIC_CODE[c] : -1;
    }

    private static int shiftJisValue(char c) {
        byte[] encoded = String.valueOf(c).getBytes(SHIFT_JIS);
        if (encoded.length != 2) {
            return -1;
        }
        return ((encoded[0] & 0xFF) << 8) | (encoded[1] & 0xFF);
    }

    private static boolean isKanjiValue(int code) {
        return code >= KANJI_SJIS_FIRST && code <= KANJI_SJIS_FIRST_LAST
                || code >= KANJI_SJIS_SECOND && code <= KANJI_SJIS_SECOND_LAST;
    }

    private static QrSegment numericSegment(String text) {
        int length = text.length();
        int groups = (length + 2) / 3;
        int[] values = new int[groups];
        int[] widths = new int[groups];
        for (int g = 0; g < groups; g++) {
            int from = g * 3;
            int to = Math.min(from + 3, length);
            int packed = 0;
            for (int i = from; i < to; i++) {
                packed = packed * 10 + (text.charAt(i) - '0');
            }
            int digits = to - from;
            values[g] = packed;
            widths[g] = digits == 1 ? 4 : digits == 2 ? 7 : 10;
        }
        return new QrSegment(QrMode.NUMERIC, values, widths, length);
    }

    private static QrSegment alphanumericSegment(String text) {
        int length = text.length();
        int pairs = length / 2;
        int extra = length % 2;
        int[] values = new int[pairs + extra];
        int[] widths = new int[pairs + extra];
        int index = 0;
        for (int p = 0; p < pairs; p++) {
            values[index] = alphanumericCode(text.charAt(2 * p)) * 45
                    + alphanumericCode(text.charAt(2 * p + 1));
            widths[index++] = 11;
        }
        if (extra == 1) {
            values[index] = alphanumericCode(text.charAt(length - 1));
            widths[index] = 6;
        }
        return new QrSegment(QrMode.ALPHANUMERIC, values, widths, length);
    }

    private static QrSegment kanjiSegment(String text) {
        int length = text.length();
        int[] values = new int[length];
        int[] widths = new int[length];
        for (int i = 0; i < length; i++) {
            int code = shiftJisValue(text.charAt(i));
            int base = code <= KANJI_SJIS_FIRST_LAST ? KANJI_SJIS_FIRST : 0xC140;
            int adjusted = code - base;
            values[i] = (adjusted >>> 8) * 0xC0 + (adjusted & 0xFF);
            widths[i] = 13;
        }
        return new QrSegment(QrMode.KANJI, values, widths, length);
    }

    private static QrSegment byteSegment(String text, Charset charset) {
        byte[] encoded = text.getBytes(charset);
        int[] values = new int[encoded.length];
        int[] widths = new int[encoded.length];
        for (int i = 0; i < encoded.length; i++) {
            values[i] = encoded[i] & 0xFF;
            widths[i] = 8;
        }
        return new QrSegment(QrMode.BYTE, values, widths, encoded.length);
    }

    // -------------------------------------------------------------------------------------------
    // mixed-mode segmentation (2.2.0): dynamic programming over the characters
    // -------------------------------------------------------------------------------------------

    /** Cost unit: sixths of a bit, so all per-character costs stay integral. */
    private static final int SIX = 6;
    private static final int NUMERIC_COST = 20;  // 10/3 bits per digit
    private static final int ALPHANUMERIC_COST = 33; // 5.5 bits per character
    private static final int BYTE_COST = 48;     // 8 bits per byte

    /**
     * Splits the text into segments of different modes with minimal total bit cost, computed per
     * version (the segment headers depend on the version group). Pure inputs (only digits, only
     * alphanumeric, only Kanji) naturally come out as the same single segment the densest-mode
     * selection produces. Kanji never mixes: if the whole text is Kanji the single Kanji segment
     * is returned, otherwise the DP only considers NUMERIC, ALPHANUMERIC and BYTE.
     *
     * @param version the QR symbol version (1-40) whose header widths apply
     */
    public static List<QrSegment> encodeOptimal(String text, Charset charset, int version) {
        if (isAllKanji(text)) {
            // Kanji never mixes: keep the historical single-segment path bit for bit.
            return List.of(kanjiSegment(text));
        }
        int n = text.length();
        // DP state per mode: minimal bit cost (in sixths of a bit) and, on equal cost, the
        // smallest segment count — compared lexicographically. The secondary criterion keeps an
        // equal-cost all-byte encoding ahead of a split, so tie cases like "Bars4J-128" keep
        // producing exactly the single-segment symbol (and match the ZXing reference).
        long[] cost = new long[3];
        long[] count = new long[3];
        long[] nextCost = new long[3];
        long[] nextCount = new long[3];
        // back pointers: for each position and mode, the mode of the previous segment start
        int[][] from = new int[3][n + 1];
        // Every segment, including the first, pays its header (4 mode bits + character count)
        // when it opens: the states start at position 0 with a freshly opened (still empty)
        // segment of each mode. A "switch" out of an empty segment costs two headers and can
        // never win, so no empty segment materializes.
        for (int m = 0; m < 3; m++) {
            cost[m] = (4 + modeAt(m).charCountBitsForVersion(version)) * (long) SIX;
            count[m] = 1;
        }

        // Pre-compute the byte lengths (a character may encode to 1-4 bytes; unpaired surrogates
        // to one '?' byte like byteSegment does). A surrogate pair is ONE character — 4 bytes in
        // UTF-8, two '?' bytes elsewhere — and never splits: the switch transition below is
        // disabled between its halves so the cost model stays exact.
        int[] byteLen = new int[n];
        for (int i = 0; i < n; i++) {
            char c = text.charAt(i);
            if (Character.isHighSurrogate(c) && i + 1 < n && Character.isLowSurrogate(text.charAt(i + 1))) {
                if (StandardCharsets.UTF_8.equals(charset)) {
                    byteLen[i] = 4;      // the pair encodes as one 4-byte character
                    byteLen[i + 1] = 0;  // ...counted with the high half
                    i++;
                } else {
                    byteLen[i] = String.valueOf(c).getBytes(charset).length; // one '?' byte
                }
            } else {
                byteLen[i] = String.valueOf(c).getBytes(charset).length;
            }
        }

        for (int i = 0; i < n; i++) {
            java.util.Arrays.fill(nextCost, Long.MAX_VALUE / 4);
            java.util.Arrays.fill(nextCount, Long.MAX_VALUE / 4);
            char c = text.charAt(i);
            boolean isDigit = c >= '0' && c <= '9';
            boolean isAlnum = alphanumericCode(c) >= 0;

            // extend a segment ending at i in mode m by character i, or start a new segment
            for (int m = 0; m < 3; m++) {
                if (cost[m] >= Long.MAX_VALUE / 4) {
                    continue;
                }
                QrMode mode = modeAt(m);
                // a surrogate pair never splits: only the high half continues/switches
                if (byteLen[i] == 0 && m != 2) {
                    continue;
                }
                // continuing mode m with character i
                if (m == 0 && isDigit || m == 1 && isAlnum || m == 2) {
                    int step = m == 0 ? NUMERIC_COST : m == 1 ? ALPHANUMERIC_COST : BYTE_COST * byteLen[i];
                    if (better(cost[m] + step, count[m], nextCost[m], nextCount[m])) {
                        nextCost[m] = cost[m] + step;
                        nextCount[m] = count[m];
                        from[m][i + 1] = m; // same segment continues
                    }
                }
                // switching modes: close the segment at i and open mode m2 at i+1
                for (int m2 = 0; m2 < 3; m2++) {
                    if (m2 == m) {
                        continue;
                    }
                    boolean ok2 = m2 == 0 ? isDigit : m2 == 1 ? isAlnum : true;
                    if (!ok2) {
                        continue;
                    }
                    // the closing segment must have consumed at least one character
                    long header = (4 + modeAt(m2).charCountBitsForVersion(version)) * SIX;
                    int step = m2 == 0 ? NUMERIC_COST : m2 == 1 ? ALPHANUMERIC_COST : BYTE_COST * byteLen[i];
                    if (better(cost[m] + header + step, count[m] + 1, nextCost[m2], nextCount[m2])) {                        nextCost[m2] = cost[m] + header + step;
                        nextCount[m2] = count[m] + 1;
                        from[m2][i + 1] = m;
                    }
                }
            }
            long[] swap = cost;
            cost = nextCost;
            nextCost = swap;
            swap = count;
            count = nextCount;
            nextCount = swap;
        }

        // pick the lexicographically smallest final state: cheapest cost first, then fewest
        // segments (which keeps equal-cost pure inputs as the single segment)
        int best = 0;
        for (int m = 1; m < 3; m++) {
            if (better(cost[m], count[m], cost[best], count[best])) {
                best = m;
            }
        }

        // backtrack: walk positions backwards, collecting (mode, from, to) runs
        int[] modeRun = new int[n];
        int m = best;
        for (int i = n; i > 0; i--) {
            modeRun[i - 1] = m;
            m = from[m][i];
        }

        // build the segments from consecutive equal-mode runs
        List<QrSegment> segments = new java.util.ArrayList<>();
        int start = 0;
        for (int i = 1; i <= n; i++) {
            if (i == n || modeRun[i] != modeRun[start]) {
                String piece = text.substring(start, i);
                QrSegment segment = switch (modeRun[start]) {
                    case 0 -> numericSegment(piece);
                    case 1 -> alphanumericSegment(piece);
                    default -> byteSegment(piece, charset);
                };
                segments.add(segment);
                start = i;
            }
        }
        return segments;
    }

    private static int modeIndex(QrMode mode) {
        return switch (mode) {
            case NUMERIC -> 0;
            case ALPHANUMERIC -> 1;
            default -> 2;
        };
    }

    /**
     * Lexicographic comparison of DP states: first the bit cost (in sixths of a bit), then the
     * segment count — the secondary criterion keeps an equal-cost all-byte encoding ahead of a
     * split (the plan's "prefer fewer segments" tie-break).
     */
    private static boolean better(long costA, long countA, long costB, long countB) {
        if (costA != costB) {
            return costA < costB;
        }
        return countA < countB;
    }

    private static QrMode modeAt(int index) {
        return switch (index) {
            case 0 -> QrMode.NUMERIC;
            case 1 -> QrMode.ALPHANUMERIC;
            default -> QrMode.BYTE;
        };
    }
}
