package org.bars4j;

import org.bars4j.api.BarcodeGenerator;
import org.bars4j.encode.api.BarcodeException;
import org.bars4j.encode.api.InvalidSymbolException;
import org.bars4j.format.CheckDigitSpec;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The generic modulo builder of {@link CheckDigitSpec} and the digit-selected spec, exercised with
 * the FEBRABAN arrecadação layout (concessionárias e tributos, codes starting with 8).
 */
class CheckDigitSpecModuloTest {

    /** FEBRABAN layout example for the mod-10 general DV (1, at position 4). */
    private static final String FEBRABAN_MOD10 = "82210000215048200974123220154098290108605940";
    /** FEBRABAN layout example for the mod-11 general DV (0, at position 4; r = 1). */
    private static final String FEBRABAN_MOD11 = "82200000215048200974123220154098290108605940";
    /** The same fields with value identifier 6 (mod 10): general DV 2. */
    private static final String ARREC_MOD10 = "82620000215048200974123220154098290108605940";
    /** The same fields with value identifier 8 (mod 11): general DV 9. */
    private static final String ARREC_MOD11 = "82890000215048200974123220154098290108605940";

    private static final CheckDigitSpec ARRECADACAO = CheckDigitSpec.byDigit(3)
            .when("67", CheckDigitSpec.modulo(10).weights(2, 1).sumProductDigits(true).at(4))
            .when("89", CheckDigitSpec.modulo(11).weights(2, 3, 4, 5, 6, 7, 8, 9).at(4));

    private static BarcodeGenerator arrecadacao() {
        return BarcodeGenerator.of("INTERLEAVED2OF5")
                .withCheckDigitSpec(ARRECADACAO)
                .withFixedLength(44)
                .withShowText(false);
    }

    private static String withoutDv(String code) {
        return code.substring(0, 3) + code.substring(4);
    }

    @Test
    void febrabanMod10VectorMatches() throws Exception {
        CheckDigitSpec mod10 = CheckDigitSpec.modulo(10).weights(2, 1).sumProductDigits(true).at(4);
        assertEquals("1", mod10.compute(withoutDv(FEBRABAN_MOD10)));
        assertEquals(FEBRABAN_MOD10, mod10.apply(withoutDv(FEBRABAN_MOD10)));
        assertDoesNotThrow(() -> mod10.verify(FEBRABAN_MOD10));
    }

    @Test
    void febrabanMod11VectorMatches() throws Exception {
        CheckDigitSpec mod11 = CheckDigitSpec.modulo(11).weights(2, 3, 4, 5, 6, 7, 8, 9).at(4);
        assertEquals("0", mod11.compute(withoutDv(FEBRABAN_MOD11)));
        assertEquals(FEBRABAN_MOD11, mod11.apply(withoutDv(FEBRABAN_MOD11)));
    }

    @Test
    void selectorPicksTheRuleFromTheValueIdentifier() throws Exception {
        assertEquals(ARREC_MOD10, ARRECADACAO.apply(withoutDv(ARREC_MOD10)));
        assertEquals(ARREC_MOD11, ARRECADACAO.apply(withoutDv(ARREC_MOD11)));
        assertDoesNotThrow(() -> ARRECADACAO.verify(ARREC_MOD10));
        assertDoesNotThrow(() -> ARRECADACAO.verify(ARREC_MOD11));
        assertTrue(ARRECADACAO.positional());
        assertEquals(4, ARRECADACAO.position());
    }

    @Test
    void unknownValueIdentifierIsRejected() {
        String payload = "825" + withoutDv(ARREC_MOD10).substring(3);
        InvalidSymbolException e = assertThrows(InvalidSymbolException.class, () -> ARRECADACAO.apply(payload));
        assertTrue(e.getMessage().contains("position 3"), e.getMessage());
    }

    @Test
    void generatorEncodesPayloadAndValidatesCompleteCode() throws Exception {
        String fromPayload = arrecadacao().toSvg(withoutDv(ARREC_MOD10));
        assertEquals(fromPayload, arrecadacao().toSvg(ARREC_MOD10));
        assertDoesNotThrow(() -> arrecadacao().toSvg(ARREC_MOD11));

        String wrong = ARREC_MOD10.substring(0, 3) + "3" + ARREC_MOD10.substring(4);
        BarcodeException e = assertThrows(BarcodeException.class, () -> arrecadacao().toSvg(wrong));
        assertTrue(e.getMessage().contains("[INTERLEAVED2OF5] Invalid check digit at position 4: expected 2 but was 3"),
                e.getMessage());
        assertThrows(BarcodeException.class, () -> arrecadacao().toSvg("1".repeat(42)));
    }

    @Test
    void arrecadacaoRoundTripsWithZxing() throws Exception {
        for (String code : new String[]{ARREC_MOD10, ARREC_MOD11}) {
            BufferedImage image = arrecadacao()
                    .with(new org.bars4j.render.RenderSpec(1, 80, 3.0, 4,
                            java.awt.Color.BLACK, java.awt.Color.WHITE, 10, 14))
                    .toImage(withoutDv(code));
            com.google.zxing.BinaryBitmap bitmap = new com.google.zxing.BinaryBitmap(
                    new com.google.zxing.common.HybridBinarizer(
                            new com.google.zxing.client.j2se.BufferedImageLuminanceSource(image)));
            com.google.zxing.Result result = new com.google.zxing.MultiFormatReader()
                    .decode(bitmap, java.util.Map.of(com.google.zxing.DecodeHintType.TRY_HARDER, Boolean.TRUE));
            assertEquals(code, result.getText());
            assertEquals(com.google.zxing.BarcodeFormat.ITF, result.getBarcodeFormat());
        }
    }

    @Test
    void presetsAreTheGenericBuilder() throws Exception {
        assertEquals(CheckDigitSpec.gs1Mod10(), CheckDigitSpec.modulo(10).weights(3, 1));
        assertEquals(CheckDigitSpec.mod10Left(),
                CheckDigitSpec.modulo(10).weights(3, 1).anchor(CheckDigitSpec.ANCHOR_LEFT));
        assertEquals(CheckDigitSpec.positionalMod11(5),
                CheckDigitSpec.modulo(11).weights(2, 3, 4, 5, 6, 7, 8, 9).mapResult(10, 1).mapResult(11, 1).at(5));
        assertEquals("1", CheckDigitSpec.gs1Mod10().compute("400638133393"));  // GTIN-13 4006381333931
        assertEquals("6", CheckDigitSpec.mod10Left().compute("123"));          // 1*3 + 2*1 + 3*3 = 14
    }

    @Test
    void defaultMod11MappingDiffersFromTheBoletoMapping() throws Exception {
        // r = 1 gives raw 10: arrecadação maps it to 0, the boleto general DV to 1.
        String payload = withoutDv(FEBRABAN_MOD11);
        assertEquals("0", CheckDigitSpec.modulo(11).weights(2, 3, 4, 5, 6, 7, 8, 9).compute(payload));
        assertEquals("1", CheckDigitSpec.modulo(11).weights(2, 3, 4, 5, 6, 7, 8, 9)
                .mapResult(10, 1).mapResult(11, 1).compute(payload));
    }

    @Test
    void builderRejectsInvalidConfigurations() {
        assertThrows(IllegalArgumentException.class, () -> CheckDigitSpec.modulo(1));
        assertThrows(IllegalArgumentException.class, () -> CheckDigitSpec.modulo(10).weights());
        assertThrows(IllegalArgumentException.class, () -> CheckDigitSpec.modulo(10).mapResult(11, 0));
        assertThrows(IllegalArgumentException.class, () -> CheckDigitSpec.modulo(11).mapResult(10, 10));
        assertThrows(IllegalArgumentException.class, () -> CheckDigitSpec.modulo(10).at(0));
        assertThrows(IllegalStateException.class, () -> CheckDigitSpec.byDigit(3).at(4));
        assertThrows(IllegalStateException.class, () -> CheckDigitSpec.modulo(10).when("1", CheckDigitSpec.gs1Mod10()));
        // the selecting digit must precede the positional check digit
        assertThrows(IllegalArgumentException.class,
                () -> CheckDigitSpec.byDigit(4).when("6", CheckDigitSpec.modulo(10).at(4)));
        assertThrows(IllegalArgumentException.class,
                () -> CheckDigitSpec.byDigit(3).when("6", CheckDigitSpec.byDigit(2)));
        assertThrows(IllegalArgumentException.class,
                () -> CheckDigitSpec.byDigit(3).when("x", CheckDigitSpec.gs1Mod10()));
    }

    @Test
    void specsHaveValueEquality() {
        CheckDigitSpec a = CheckDigitSpec.modulo(10).weights(2, 1).sumProductDigits(true).at(4);
        CheckDigitSpec b = CheckDigitSpec.modulo(10).weights(2, 1).sumProductDigits(true).at(4);
        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        assertNotEquals(a, a.sumProductDigits(false));
        assertNotEquals(a, a.appended());
        assertFalse(a.toString().isEmpty());
        assertEquals(ARRECADACAO, CheckDigitSpec.byDigit(3)
                .when("67", CheckDigitSpec.modulo(10).weights(2, 1).sumProductDigits(true).at(4))
                .when("89", CheckDigitSpec.modulo(11).weights(2, 3, 4, 5, 6, 7, 8, 9).at(4)));
    }
}
