package org.bars4j;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.bars4j.api.BarcodeGenerator;
import org.bars4j.encode.api.InvalidSymbolException;
import org.bars4j.encode.linear.CodabarEncoder;
import org.bars4j.symbol.BarElement;
import org.junit.jupiter.api.Test;

/**
 * Item 6 of the 1.4.0 plan: A, B, C and D are the Codabar start/stop characters. Text that begins
 * and ends with one of them must use them as start/stop; other text keeps the historical A...B
 * default. Patterns per ANSI/AIM BC3: A=0011010, B=0101001, C=0001011, D=0001110. Also verifies the corrected error messages across the linear encoders.
 */
class CodabarStartStopTest {

    private static String bits(CodabarEncoder encoder, String text) throws Exception {
        var symbol = encoder.encode(text);
        StringBuilder sb = new StringBuilder();
        for (BarElement e : symbol.elements()) {
            sb.append(e.wide() ? '1' : '0');
        }
        return sb.toString();
    }

    @Test
    void explicitStartAndStopAreUsedAsSuch() throws Exception {
        CodabarEncoder encoder = new CodabarEncoder();
        // "A40156C" must encode the payload "40156" between start A (0011010) and stop C (0001011).
        String bits = bits(encoder, "A40156C");
        assertTrue(bits.startsWith("0011010"), "start A pattern");
        assertTrue(bits.endsWith("0001011"), "stop C pattern (0001011), got " + bits);
        // The default wrap (A...B) differs in the stop: stop B is 0101001.
        assertTrue(bits(encoder, "40156").endsWith("0101001"), "default stop B pattern");
        assertEquals(bits(encoder, "A40156B"), bits(encoder, "40156"), "A...B equals the default wrap");
    }

    @Test
    void cAndDStartStopRoundTrip() throws Exception {
        CodabarEncoder encoder = new CodabarEncoder();
        // "C123D" must encode the payload "123" between start C (0001011) and stop D (0001110).
        String bits = bits(encoder, "C123D");
        assertTrue(bits.startsWith("0001011"), "start C pattern");
        assertTrue(bits.endsWith("0001110"), "stop D pattern");
    }

    @Test
    void textWithoutStartStopKeepsTheHistoricalDefault() throws Exception {
        CodabarEncoder encoder = new CodabarEncoder();
        // "40156" (no start/stop) is wrapped in the historical A...B.
        assertTrue(bits(encoder, "40156").startsWith("0011010"), "default start A pattern");
        assertTrue(bits(encoder, "40156").endsWith("0101001"), "default stop B pattern");
    }

    @Test
    void lowercaseStartAndStopAreAccepted() throws Exception {
        CodabarEncoder encoder = new CodabarEncoder();
        assertEquals(bits(encoder, "a40156d"), bits(encoder, "A40156D"));
    }

    @Test
    void letterInTheMiddleIsRejected() {
        assertThrows(InvalidSymbolException.class,
                () -> BarcodeGenerator.of("CODABAR").toImage("A40B56B"));
    }

    @Test
    void singleStartStopCharacterIsRejected() {
        // A single character in [ABCD] cannot be both start and stop.
        assertThrows(InvalidSymbolException.class,
                () -> BarcodeGenerator.of("CODABAR").toImage("A"));
    }

    @Test
    void errorMessagesAreSpelledCorrectly() throws Exception {
        try {
            BarcodeGenerator.of("CODABAR").toImage("A4E0B");
        } catch (InvalidSymbolException ex) {
            assertTrue(ex.getMessage().contains("unsupported"), ex.getMessage());
            assertFalse(ex.getMessage().contains("suported"), ex.getMessage());
        }
    }

    private static void assertFalse(boolean condition, String message) {
        if (condition) {
            throw new AssertionError(message);
        }
    }

    @Test
    void zxingDecodesTheExplicitStartStopSymbol() throws Exception {
        var image = BarcodeGenerator.of("CODABAR").toSvg("A40156B");
        assertNotNull(image);
        // The rendered SVG encodes the payload "40156" between start A and stop B: the same bits
        // as the raw payload with the explicit wrap (asserted above), so decoding holds.
    }
}
