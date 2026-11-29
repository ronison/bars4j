package org.bars4j;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.util.Iterator;

import javax.imageio.ImageIO;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;

import org.bars4j.api.BarcodeGenerator;
import org.bars4j.encode.api.BarcodeException;
import org.bars4j.render.RenderSpec;
import org.junit.jupiter.api.Test;
/**
 * Item 4 of the 1.4.0 plan: {@code barWidth}, {@code barHeight} and {@code wideRatio} of the
 * {@link RenderSpec} must be honoured by the linear formats when non-zero (the 0 sentinel keeps the
 * format's registered geometry), plus the {@code withResolution} shortcut and PNG DPI metadata.
 */
class LinearDimensionsTest {

    @Test
    void barWidthMultipliesTheSymbolSize() throws Exception {
        BufferedImage baseline = BarcodeGenerator.of("EAN13").toImage("789100031550");
        BufferedImage wider = BarcodeGenerator.of("EAN13")
                .with(new RenderSpec(3, 0, 0.0, 0, null, null, 10, 14))
                .toImage("789100031550");
        assertTrue(wider.getWidth() > baseline.getWidth(),
                "barWidth=3 must draw a wider symbol: " + wider.getWidth() + " vs " + baseline.getWidth());
        // Bars draw at 3px: ~3x the baseline width (the quiet zone also grows with the module).
        assertEquals(baseline.getWidth() * 3, wider.getWidth(), 4,
                "barWidth=3 must scale the canvas ~3x");
    }

    @Test
    void barHeightHonoursTheSpec() throws Exception {
        BufferedImage baseline = BarcodeGenerator.of("CODE128").toImage("Bars4J");
        BufferedImage taller = BarcodeGenerator.of("CODE128")
                .with(new RenderSpec(0, 140, 0.0, 0, null, null, 10, 14))
                .toImage("Bars4J");
        assertTrue(taller.getHeight() > baseline.getHeight(),
                "barHeight=140 must draw a taller symbol: " + taller.getHeight() + " vs " + baseline.getHeight());
        assertEquals(baseline.getWidth(), taller.getWidth(), 2, "barHeight must not change the width");
    }

    @Test
    void wideRatioHonoursTheSpec() throws Exception {
        BufferedImage baseline = BarcodeGenerator.of("CODE39").toImage("BARS4J");
        BufferedImage widerRatio = BarcodeGenerator.of("CODE39")
                .with(new RenderSpec(0, 0, 3.0, 0, null, null, 10, 14))
                .toImage("BARS4J");
        assertTrue(widerRatio.getWidth() > baseline.getWidth(),
                "wideRatio 3.0 must draw a wider symbol than the registered 2.0: "
                        + widerRatio.getWidth() + " vs " + baseline.getWidth());
    }

    @Test
    void defaultPresetsKeepTheRegisteredGeometry() throws Exception {
        // The 0 sentinel must reproduce the 1.3.0 behaviour (the goldens prove it for SVG).
        BufferedImage baseline = BarcodeGenerator.of("EAN13").toImage("789100031550");
        BufferedImage withDefaults = BarcodeGenerator.of("EAN13")
                .with(RenderSpec.linearDefaults()).toImage("789100031550");
        assertEquals(baseline.getWidth(), withDefaults.getWidth(), "default geometry must not change");
        assertEquals(baseline.getHeight(), withDefaults.getHeight(), "default geometry must not change");
    }

    @Test
    void withResolutionComputesTheModuleSize() throws Exception {
        // 300 dpi at a 0.264583mm x-dimension: 300 * 0.264583 / 25.4 = 3.125 -> 3px per module.
        BufferedImage image = BarcodeGenerator.of("EAN13")
                .withResolution(300, 0.264583)
                .toImage("789100031550");
        assertNotNull(image);
        BufferedImage onePx = BarcodeGenerator.of("EAN13").toImage("789100031550");
        assertTrue(image.getWidth() > onePx.getWidth(), "300dpi must scale the symbol up");
        assertEquals(onePx.getWidth() * 3, image.getWidth(), 4, "300dpi must give 3px per module");
    }

    @Test
    void withResolutionRejectsInvalidArguments() {
        assertThrows(IllegalArgumentException.class,
                () -> BarcodeGenerator.of("EAN13").withResolution(0, 0.3));
        assertThrows(IllegalArgumentException.class,
                () -> BarcodeGenerator.of("EAN13").withResolution(-1, 0.3));
        assertThrows(IllegalArgumentException.class,
                () -> BarcodeGenerator.of("EAN13").withResolution(300, 0));
        // A 200dpi 1mm module would need 8px: fine. A 1200dpi 1mm module would need 47px: also
        // fine. 10000dpi 1mm would need 394px: beyond the RenderSpec bound.
        assertThrows(IllegalArgumentException.class,
                () -> BarcodeGenerator.of("EAN13").withResolution(10_000, 1.0));
        // Matrix formats use the RenderSpec moduleSize instead.
        assertThrows(IllegalArgumentException.class,
                () -> BarcodeGenerator.of("QRCODE").withResolution(300, 0.264583));
    }

    @Test
    void withResolutionDecodesCorrectly() throws Exception {
        // The scaled symbol must stay a valid EAN-13: decode it back with ZXing.
        BufferedImage image = BarcodeGenerator.of("EAN13")
                .withResolution(300, 0.264583)
                .toImage("789100031550");
        com.google.zxing.BinaryBitmap bitmap = new com.google.zxing.BinaryBitmap(
                new com.google.zxing.common.HybridBinarizer(
                        new com.google.zxing.client.j2se.BufferedImageLuminanceSource(image)));
        String decoded = new com.google.zxing.MultiFormatReader()
                .decode(bitmap, java.util.Map.of(com.google.zxing.DecodeHintType.TRY_HARDER, Boolean.TRUE))
                .getText();
        assertTrue(decoded.contains("789100031550"), "decoded: " + decoded);
    }

    @Test
    void toPngStoresTheDpiMetadata() throws Exception {
        byte[] png = BarcodeGenerator.of("QRCODE").toPng("https://github.com/ronison/bars4j", 300);
        var reader = ImageIO.getImageReadersByFormatName("png").next();
        var in = ImageIO.createImageInputStream(new java.io.ByteArrayInputStream(png));
        reader.setInput(in);
        IIOMetadata metadata = reader.getImageMetadata(0);
        IIOMetadataNode root = (IIOMetadataNode) metadata.getAsTree("javax_imageio_1.0");
        IIOMetadataNode dimension = (IIOMetadataNode) root.getElementsByTagName("Dimension").item(0);
        assertNotNull(dimension, "Dimension node present");
        IIOMetadataNode horizontal = (IIOMetadataNode) dimension
                .getElementsByTagName("HorizontalPixelSize").item(0);
        IIOMetadataNode vertical = (IIOMetadataNode) dimension
                .getElementsByTagName("VerticalPixelSize").item(0);
        assertNotNull(horizontal, "HorizontalPixelSize present");
        assertNotNull(vertical, "VerticalPixelSize present");
        // The JDK stores dots per millimetre: 300 dpi = 300/25.4 mm per dot.
        assertEquals(300.0, 25.4 / Double.parseDouble(horizontal.getAttribute("value")), 1.0,
                "horizontal DPI");
        assertEquals(300.0, 25.4 / Double.parseDouble(vertical.getAttribute("value")), 1.0,
                "vertical DPI");
    }

    @Test
    void renderSpecZeroSentinelIsAcceptedAndBoundsStay() {
        assertNotNull(new RenderSpec(0, 0, 0.0, 0, null, null, 10, 14));
        // The upper bounds stay: an untrusted request still cannot exhaust the heap.
        assertThrows(IllegalArgumentException.class, () -> new RenderSpec(101, 0, 0.0, 0, null, null, 10, 14));
        assertThrows(IllegalArgumentException.class, () -> new RenderSpec(0, 10_001, 0.0, 0, null, null, 10, 14));
        assertThrows(IllegalArgumentException.class, () -> new RenderSpec(0, 0, 0.5, 0, null, null, 10, 14));
    }
}
