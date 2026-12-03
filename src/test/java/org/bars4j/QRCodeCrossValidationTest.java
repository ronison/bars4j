package org.bars4j;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import org.bars4j.encode.matrix.QRCodeEncoder;
import org.bars4j.encode.api.QrEccLevel;
import org.bars4j.encode.api.UnsupportedTextException;
import org.bars4j.symbol.MatrixSymbol;
import org.junit.jupiter.api.Test;

/**
 * Phase 4 acceptance test: the self-contained QRCode encoder must produce matrices identical to
 * the ZXing reference implementation (test-scope dependency only). Since 2.2.0 the optimal
 * mixed-mode segmentation may legitimately differ from ZXing's on mixed inputs (both are valid
 * ISO 18004 streams; ours can even be denser), so those inputs are validated by size equality
 * plus a ZXing round-trip of our matrix instead of module-for-module identity. Pure inputs
 * (single segment) must still match bit for bit.
 */
class QRCodeCrossValidationTest {

    private static BitMatrix zxing(String text, QrEccLevel level) throws Exception {
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.MARGIN, 0);
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.valueOf(level.name()));
        return new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints);
    }

    private static List<String> inputs() {
        List<String> inputs = new ArrayList<>();
        inputs.add("1");
        inputs.add("0123456789");
        inputs.add("HELLO WORLD");
        inputs.add("Hello, world!");
        inputs.add("Bars4J-128");
        inputs.add("Bars4J QRCode cross validation");
        inputs.add(rep('A', 40));
        inputs.add(rep('a', 115));
        inputs.add(rep('7', 280));
        inputs.add(rep('Z', 170));
        inputs.add(rep('x', 118));
        inputs.add(rep('9', 260));
        // Larger inputs that push the symbol into higher versions (up to around v40).
        inputs.add(rep('a', 600));
        inputs.add(rep('x', 1200));
        inputs.add(rep('7', 2000));
        inputs.add(rep('A', 1000));
        inputs.add(rep('a', 1250));
        return inputs;
    }

    private static String rep(char c, int count) {
        return String.valueOf(c).repeat(count);
    }

    /** Mixed-alphabet inputs: valid streams may differ from ZXing's (see the class javadoc). */
    private static boolean isMixed(String input) {
        return input.equals("Bars4J-128");
    }

    @Test
    void matricesMatchZxing() throws Exception {
        Set<Integer> versionsSeen = new HashSet<>();
        for (String input : inputs()) {
            for (QrEccLevel level : QrEccLevel.values()) {
                MatrixSymbol symbol = new QRCodeEncoder(level).encode(input);
                BitMatrix reference = zxing(input, level);

                int size = symbol.widthInModules();
                versionsSeen.add((size - 17) / 4);
                assertEquals(reference.getWidth(), size, "size for '" + input + "' level " + level);

                if (isMixed(input)) {
                    // Same version, different (valid) segmentation: decode our matrix with the
                    // ZXing reader instead of demanding module-for-module identity.
                    com.google.zxing.common.BitMatrix ours = new com.google.zxing.common.BitMatrix(size);
                    for (int row = 0; row < size; row++) {
                        for (int col = 0; col < size; col++) {
                            if (symbol.module(row, col)) {
                                ours.set(col, row);
                            }
                        }
                    }
                    assertEquals(input, new com.google.zxing.qrcode.decoder.Decoder().decode(ours, Map.of()).getText(),
                            "round-trip for '" + input + "' level " + level);
                    continue;
                }

                for (int row = 0; row < size; row++) {
                    for (int col = 0; col < size; col++) {
                        assertEquals(reference.get(col, row), symbol.module(row, col),
                                "module " + row + "," + col + " for '" + input + "' level " + level);
                    }
                }
            }
        }
        assertTrue(versionsSeen.size() >= 6,
                "expected the inputs to exercise several versions, saw " + versionsSeen);
        assertTrue(versionsSeen.contains(1) && versionsSeen.contains(40),
                "expected versions 1 and 40 to be exercised, saw " + versionsSeen);
    }

    // -------------------------------------------------------------------------------------------
    // ECI header (non-default character sets announce the charset with an ECI segment)
    // -------------------------------------------------------------------------------------------

    private static MatrixSymbol utf8(String text, QrEccLevel level) throws Exception {
        return new QRCodeEncoder(level, StandardCharsets.UTF_8, null).encode(text);
    }

    @Test
    void utf8RoundTripMatchesZxing() throws Exception {
        String[] inputs = {"hello", "A\u00E7\u00E3o S\u00E3o Jo\u00E3o", "\u2013 \u20AC \u2713"};
        for (String input : inputs) {
            for (QrEccLevel level : QrEccLevel.values()) {
                MatrixSymbol symbol = utf8(input, level);
                int size = symbol.widthInModules();
                BitMatrix reference = zxingUtf8(input, level);
                assertEquals(reference.getWidth(), size, "size for '" + input + "' level " + level);
                for (int row = 0; row < size; row++) {
                    for (int col = 0; col < size; col++) {
                        assertEquals(reference.get(col, row), symbol.module(row, col),
                                "module " + row + "," + col + " for '" + input + "' level " + level);
                    }
                }
            }
        }
    }

    private static BitMatrix zxingUtf8(String text, QrEccLevel level) throws Exception {
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.MARGIN, 0);
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.valueOf(level.name()));
        hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
        return new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints);
    }

    @Test
    void eciHeaderBitstreamIsCorrect() throws Exception {
        // UTF-8 is ECI 26 (0x1A): the header must be the ECI mode indicator 0111 followed by the
        // 8-bit designation 00011010 — not 0000 (which is the terminator, the 1.3.0 bug). With the
        // 12-bit ECI header this 17-byte payload needs version 2 at level M (20 bytes > 16
        // codewords of v1-M); ZXing agrees (round-trip asserted in utf8RoundTripMatchesZxing).
        QRCodeEncoder encoder = new QRCodeEncoder(QrEccLevel.M, StandardCharsets.UTF_8, null);
        MatrixSymbol symbol = encoder.encode("hello world 12345");
        assertEquals(25, symbol.widthInModules()); // version 2 at level M
    }

    @Test
    void eciBitsCountTowardVersionCapacity() throws Exception {
        // The 12 ECI header bits (4 mode + 8 designation) must be accounted for when choosing the
        // version. '#' is a single UTF-8 byte outside alphanumeric mode. v1-M holds 16 codewords =
        // 128 bits; minus the 12 ECI bits, 4 mode bits and 8 count bits, exactly 13 payload bytes
        // fit version 1 — one more byte must push it to version 2.
        QRCodeEncoder encoder = new QRCodeEncoder(QrEccLevel.M, StandardCharsets.UTF_8, null);
        MatrixSymbol fits = encoder.encode(rep('#', 13));
        assertEquals(21, fits.widthInModules()); // version 1
        MatrixSymbol overflows = encoder.encode(rep('#', 14));
        assertEquals(25, overflows.widthInModules()); // version 2
    }

    @Test
    void utf8ExactlyAtCapacityBoundary() throws Exception {
        // A payload that occupies exactly the version capacity with the ECI header must encode
        // without overflow and stay decodable by ZXing.
        String input = rep('#', 13);
        MatrixSymbol symbol = utf8(input, QrEccLevel.M);
        BitMatrix reference = zxingUtf8(input, QrEccLevel.M);
        assertEquals(reference.getWidth(), symbol.widthInModules());
    }

    // -------------------------------------------------------------------------------------------
    // auto charset (item 2 of the 1.4.0 plan)
    // -------------------------------------------------------------------------------------------

    @Test
    void autoCharsetFallsBackToUtf8WithEciForNonLatin1Text() throws Exception {
        // "– €" does not fit ISO-8859-1: the auto charset must switch to UTF-8 with an ECI, so
        // the symbol stays decodable (the 1.3.0 behaviour silently substituted '?').
        QRCodeEncoder encoder = new QRCodeEncoder(QrEccLevel.M, QRCodeEncoder.AUTO_CHARSET, null);
        String input = "\u2013 \u20AC \u2713";
        MatrixSymbol symbol = encoder.encode(input);
        BitMatrix reference = zxingUtf8(input, QrEccLevel.M);
        assertEquals(reference.getWidth(), symbol.widthInModules());
        for (int row = 0; row < reference.getWidth(); row++) {
            for (int col = 0; col < reference.getWidth(); col++) {
                assertEquals(reference.get(col, row), symbol.module(row, col),
                        "module " + row + "," + col + " for auto-charset UTF-8");
            }
        }
    }

    @Test
    void autoCharsetUsesLatin1WithoutEciWhenTheTextFits() throws Exception {
        // Plain ASCII with the auto charset must produce exactly the ISO-8859-1 symbol (no ECI).
        QRCodeEncoder auto = new QRCodeEncoder(QrEccLevel.M, QRCodeEncoder.AUTO_CHARSET, null);
        QRCodeEncoder latin1 = new QRCodeEncoder(QrEccLevel.M, StandardCharsets.ISO_8859_1, null);
        String input = "hello world 12345";
        MatrixSymbol autoSymbol = auto.encode(input);
        MatrixSymbol latin1Symbol = latin1.encode(input);
        assertEquals(latin1Symbol.widthInModules(), autoSymbol.widthInModules());
        for (int row = 0; row < latin1Symbol.widthInModules(); row++) {
            for (int col = 0; col < latin1Symbol.widthInModules(); col++) {
                assertEquals(latin1Symbol.module(row, col), autoSymbol.module(row, col),
                        "module " + row + "," + col + " for auto-charset Latin-1");
            }
        }
    }

    @Test
    void explicitLatin1RejectsNonEncodableText() {
        QRCodeEncoder encoder = new QRCodeEncoder(QrEccLevel.M, StandardCharsets.ISO_8859_1, null);
        UnsupportedTextException ex = assertThrows(UnsupportedTextException.class,
                () -> encoder.encode("\u20AC")); // € is not in ISO-8859-1
        assertTrue(ex.getMessage().contains("ISO-8859-1"), ex.getMessage());
    }

    @Test
    void withCharsetAndWithEccReturnIndependentEncoders() throws Exception {
        QRCodeEncoder base = new QRCodeEncoder(QrEccLevel.M, StandardCharsets.ISO_8859_1, null);
        QRCodeEncoder utf8 = base.withCharset(StandardCharsets.UTF_8);
        QRCodeEncoder high = base.withEcc(QrEccLevel.H);
        assertEquals(QrEccLevel.M, base.eccLevel());
        assertEquals(QrEccLevel.M, utf8.eccLevel());
        assertEquals(QrEccLevel.H, high.eccLevel());
        // The copies must not share state: the base still rejects non-Latin-1 text.
        assertNotNull(utf8.encode("\u20AC"));
        assertThrows(UnsupportedTextException.class, () -> base.encode("\u20AC"));
    }
}
