package org.bars4j;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;

import org.bars4j.api.BarcodeGenerator;
import org.bars4j.encode.api.QrEccLevel;
import org.bars4j.render.RenderSpec;
import org.junit.jupiter.api.Test;

/**
 * Item 2 of the 1.4.0 plan: the QR charset and ECC level must be reachable through the public
 * {@link BarcodeGenerator} API, and formats without the corresponding option must reject the call
 * with an {@link UnsupportedOperationException} (a configuration error, not a rendering failure).
 */
class GeneratorCharsetEccTest {

    private static final RenderSpec SPEC = RenderSpec.matrixDefaults();

    @Test
    void qrcodeDefaultEncodesNonLatin1TextWithoutLoss() throws Exception {
        // The registered QRCODE format uses the auto charset: non-Latin-1 text switches to UTF-8
        // with an ECI, so the round-trip keeps the original characters.
        String text = "\u2013 \u20AC \u2713"; // – € ✓
        var image = BarcodeGenerator.of("QRCODE").with(SPEC).toImage(text);
        assertEquals(text, decode(image));
    }

    @Test
    void qrcodeWithEccHGeneratesALargerSymbolThanM() throws Exception {
        String text = "Bars4J charset and ECC";
        var imageM = BarcodeGenerator.of("QRCODE").with(SPEC).withEcc(QrEccLevel.M).toImage(text);
        var imageH = BarcodeGenerator.of("QRCODE").with(SPEC).withEcc(QrEccLevel.H).toImage(text);
        assertNotNull(imageM);
        assertNotNull(imageH);
        assertTrue(imageH.getWidth() > imageM.getWidth(),
                "level H needs a larger symbol than M for the same text: "
                        + imageH.getWidth() + " vs " + imageM.getWidth());
        assertEquals(text, decode(imageH));
    }

    @Test
    void qrcodeWithExplicitUtf8RoundTrips() throws Exception {
        String text = "A\u00E7\u00E3o S\u00E3o Jo\u00E3o";
        var image = BarcodeGenerator.of("QRCODE").with(SPEC)
                .withCharset(StandardCharsets.UTF_8).toImage(text);
        assertEquals(text, decode(image));
    }

    @Test
    void qrcodeWithExplicitLatin1RejectsNonEncodableText() {
        assertThrows(org.bars4j.encode.api.BarcodeException.class,
                () -> BarcodeGenerator.of("QRCODE").with(SPEC)
                        .withCharset(StandardCharsets.ISO_8859_1).toImage("\u20AC"));
    }

    @Test
    void aztecAcceptsACharsetChoice() throws Exception {
        var image = BarcodeGenerator.of("AZTEC").with(SPEC)
                .withCharset(StandardCharsets.UTF_8).toImage("A\u00E7\u00E3o");
        assertNotNull(image);
    }

    @Test
    void formatsWithoutCharsetChoiceThrow() {
        assertThrows(UnsupportedOperationException.class,
                () -> BarcodeGenerator.of("DATAMATRIX").withCharset(StandardCharsets.UTF_8));
        assertThrows(UnsupportedOperationException.class,
                () -> BarcodeGenerator.of("PDF417").withCharset(StandardCharsets.UTF_8));
        assertThrows(UnsupportedOperationException.class,
                () -> BarcodeGenerator.of("EAN13").withCharset(StandardCharsets.UTF_8));
    }

    @Test
    void formatsWithoutEccChoiceThrow() {
        assertThrows(UnsupportedOperationException.class,
                () -> BarcodeGenerator.of("DATAMATRIX").withEcc(QrEccLevel.H));
        assertThrows(UnsupportedOperationException.class,
                () -> BarcodeGenerator.of("EAN13").withEcc(QrEccLevel.H));
    }

    private static String decode(java.awt.image.BufferedImage image) throws Exception {
        BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(
                new BufferedImageLuminanceSource(image)));
        return new QRCodeReader().decode(bitmap, java.util.Map.of()).getText();
    }
}
