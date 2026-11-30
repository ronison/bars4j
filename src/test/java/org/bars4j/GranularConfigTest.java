package org.bars4j;

import org.bars4j.api.BarcodeGenerator;
import org.bars4j.encode.api.BarcodeException;
import org.bars4j.format.CheckDigitSpec;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The granular configuration parameters that replace business-specific format ids: a generic
 * symbology (e.g. Interleaved 2 of 5) supports a business layout through
 * {@code withCheckDigitSpec(...)}, {@code withFixedLength(...)}, {@code withShowText(...)} —
 * the FEBRABAN boleto barcode without a dedicated BOLETO registry entry.
 */
class GranularConfigTest {

    /** The official Banpara boleto vector (validated against the FEBRABAN spec). */
    private static final String BANPARA_CODE = "03794819000000199900000999100650000000000402";

    private static BarcodeGenerator boleto() {
        return BarcodeGenerator.of("INTERLEAVED2OF5")
                .withCheckDigitSpec(CheckDigitSpec.positionalMod11(5))
                .withFixedLength(44)
                .withShowText(false);
    }

    @Test
    void positionalMod11ComputesTheFebrabanDv() throws Exception {
        BarcodeGenerator generator = BarcodeGenerator.of("INTERLEAVED2OF5")
                .withCheckDigitSpec(CheckDigitSpec.positionalMod11(5))
                .withFixedLength(44);
        String payload43 = BANPARA_CODE.substring(0, 4) + BANPARA_CODE.substring(5);
        assertEquals("4", generator.checkSum(payload43), "Banpara general DV");
    }

    @Test
    void payloadGetsTheDvInsertedAtPosition5() throws Exception {
        String payload43 = BANPARA_CODE.substring(0, 4) + BANPARA_CODE.substring(5);
        String svg = boleto().toSvg(payload43);
        assertTrue(svg.startsWith("<?xml"), "SVG document");
        assertFalse(svg.contains("<text"), "no human-readable label on the boleto layout");
    }

    @Test
    void completeCodeIsAcceptedAndWrongDvRejected() {
        // The complete Banpara code (DV 4 at position 5) is accepted.
        assertDoesNotThrow(() -> boleto().toSvg(BANPARA_CODE));
        // A wrong DV at position 5 is rejected.
        String wrongDv = "03795819000000199900000999100650000000000402";
        BarcodeException e = assertThrows(BarcodeException.class, () -> boleto().toSvg(wrongDv));
        assertTrue(e.getMessage().contains("position 5"), e.getMessage());
        // Changing any other digit also changes the DV: caught as well.
        String otherChanged = "03794819000000199900000999100650000000000502";
        assertThrows(BarcodeException.class, () -> boleto().toSvg(otherChanged));
    }

    @Test
    void appendedMod10MatchesTheEncodersOwnChecksum() throws Exception {
        // The appended mod-10 spec (weights anchored right) reproduces the I2of5 check digit.
        BarcodeGenerator generator = BarcodeGenerator.of("INTERLEAVED2OF5")
                .withCheckDigitSpec(CheckDigitSpec.gs1Mod10());
        assertEquals("0", generator.checkSum("987654321092"));
        // Same as the encoder's own strategy.
        assertEquals("0", BarcodeGenerator.of("INTERLEAVED2OF5").checkSum("987654321092"));
    }

    @Test
    void mod10AnchoringSideMatters() throws Exception {
        // Left anchoring weights the first digit with 3; right anchoring the last.
        assertEquals("4", CheckDigitSpec.mod10Left().compute("13"), "1*3 + 3*1 = 6 -> 4");
        assertEquals("0", CheckDigitSpec.gs1Mod10().compute("13"), "1*1 + 3*3 = 10 -> 0");
    }

    @Test
    void fixedLengthTellsPayloadFromCompleteCode() throws Exception {
        // ITF-14: an explicit fixedLength of 14 keeps the registered behaviour: a 14-digit code
        // is kept verbatim (the encoder validates), a 13-digit payload gets the check digit.
        BarcodeGenerator generator = BarcodeGenerator.of("ITF14").withFixedLength(14);
        String svg = generator.toSvg("1540014128876");
        assertTrue(svg.startsWith("<?xml"));
        // The ITF-14 encoder computes the DV over a 13- or 14-digit input.
        assertEquals("3", generator.checkSum("1540014128876"));
    }

    @Test
    void fixedLengthValidatesItsRange() {
        assertThrows(IllegalArgumentException.class,
                () -> BarcodeGenerator.of("ITF14").withFixedLength(0));
        assertThrows(IllegalArgumentException.class,
                () -> BarcodeGenerator.of("ITF14").withFixedLength(-5));
    }

    @Test
    void matrixFormatsRejectTheGranularParameters() {
        assertThrows(IllegalArgumentException.class,
                () -> BarcodeGenerator.of("QRCODE").withCheckDigitSpec(CheckDigitSpec.gs1Mod10()));
        assertThrows(IllegalArgumentException.class,
                () -> BarcodeGenerator.of("QRCODE").withFixedLength(44));
        assertThrows(IllegalArgumentException.class,
                () -> BarcodeGenerator.of("QRCODE").withShowText(false));
        assertThrows(IllegalArgumentException.class,
                () -> BarcodeGenerator.of("QRCODE").withShowCheckDigit(false));
    }

    @Test
    void showTextTogglesTheHumanReadableLabel() throws Exception {
        BarcodeGenerator withLabel = BarcodeGenerator.of("INTERLEAVED2OF5").withShowText(true);
        BarcodeGenerator withoutLabel = BarcodeGenerator.of("INTERLEAVED2OF5").withShowText(false);
        assertTrue(withLabel.toSvg("9876543210921").contains("<text"));
        assertFalse(withoutLabel.toSvg("9876543210921").contains("<text"));
    }

    @Test
    void checkDigitSpecIsNullForRegisteredFormats() {
        // Registered formats derive their strategy from the encoder; the override is unset.
        assertEquals(null, ((org.bars4j.format.LinearBarcodeFormat)
                org.bars4j.format.BarcodeRegistry.getInstance().get("INTERLEAVED2OF5")).checkDigitSpec());
    }

    // --- 2.0.1 fixes -------------------------------------------------------------------------

    @Test
    void fixedLengthRejectsAPayloadMoreThanOneDigitShort() {
        // 41 digits + DV = 42: an even, encodable I2of5 that must not pass as a 44-digit boleto.
        assertThrows(BarcodeException.class, () -> boleto().toSvg("1".repeat(41)));
        assertThrows(BarcodeException.class, () -> boleto().toSvg(BANPARA_CODE.substring(0, 30)));
        // Without a check digit the text itself must have the fixed length.
        assertThrows(BarcodeException.class, () -> BarcodeGenerator.of("INTERLEAVED2OF5")
                .withCheckDigit(false).withFixedLength(10).toSvg("1234"));
        assertDoesNotThrow(() -> BarcodeGenerator.of("INTERLEAVED2OF5")
                .withCheckDigit(false).withFixedLength(4).toSvg("1234"));
        // The 43-digit payload and the 44-digit code keep working.
        assertDoesNotThrow(() -> boleto().toSvg(BANPARA_CODE));
        assertDoesNotThrow(() -> boleto().toSvg(BANPARA_CODE.substring(0, 4) + BANPARA_CODE.substring(5)));
    }

    @Test
    void checkDigitSpecIsRejectedWhereItWouldBeIgnoredOrChangeTheData() {
        // Mandatory check digits: a spec would silently rewrite the GTIN.
        for (String id : new String[]{"EAN13", "EAN8", "UPCA", "UPCE", "ITF14"}) {
            assertThrows(IllegalArgumentException.class,
                    () -> BarcodeGenerator.of(id).withCheckDigitSpec(CheckDigitSpec.positionalMod11(5)), id);
        }
        // No external check digit (or turned off): the spec would be silently ignored.
        assertThrows(IllegalArgumentException.class,
                () -> BarcodeGenerator.of("CODE39").withCheckDigitSpec(CheckDigitSpec.gs1Mod10()));
        assertThrows(IllegalArgumentException.class, () -> BarcodeGenerator.of("INTERLEAVED2OF5")
                .withCheckDigit(false).withCheckDigitSpec(CheckDigitSpec.gs1Mod10()));
        // null (restore the encoder's strategy) stays allowed everywhere.
        assertDoesNotThrow(() -> BarcodeGenerator.of("EAN13").withCheckDigitSpec(null));
    }

    @Test
    void turningTheCheckDigitOffDropsTheSpec() throws Exception {
        BarcodeGenerator off = boleto().withCheckDigit(false);
        assertEquals(null, ((org.bars4j.format.LinearBarcodeFormat) formatOf(off)).checkDigitSpec());
        // With the check digit off a 44-digit code is encoded verbatim, wrong DV included.
        String wrongDv = BANPARA_CODE.substring(0, 4) + "9" + BANPARA_CODE.substring(5);
        assertDoesNotThrow(() -> off.toSvg(wrongDv));
    }

    @Test
    void checkDigitSpecRejectsNonNumericPayloads() {
        assertThrows(BarcodeException.class,
                () -> CheckDigitSpec.positionalMod11(5).compute("A" + "1".repeat(42)));
        assertThrows(BarcodeException.class, () -> CheckDigitSpec.gs1Mod10().compute("12-34"));
        assertThrows(BarcodeException.class, () -> boleto().checkSum("A" + "1".repeat(42)));
        // A 44-digit input with a letter is reported as non-numeric, not as a wrong DV.
        BarcodeException e = assertThrows(BarcodeException.class, () -> boleto().toSvg("A" + BANPARA_CODE.substring(1)));
        assertTrue(e.getMessage().contains("numeric"), e.getMessage());
    }

    private static Object formatOf(BarcodeGenerator generator) throws Exception {
        java.lang.reflect.Field f = BarcodeGenerator.class.getDeclaredField("format");
        f.setAccessible(true);
        return f.get(generator);
    }

    private static void assertDoesNotThrow(ThrowingRunnable runnable) {
        try {
            runnable.run();
        } catch (Exception e) {
            throw new AssertionError("unexpected exception: " + e.getMessage(), e);
        }
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }
}
