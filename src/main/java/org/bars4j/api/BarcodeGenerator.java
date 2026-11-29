package org.bars4j.api;

import java.awt.image.BufferedImage;

import org.bars4j.encode.api.BarcodeException;
import org.bars4j.encode.api.QrEccLevel;
import org.bars4j.format.BarcodeFormat;
import org.bars4j.format.BarcodeRegistry;
import org.bars4j.format.CheckDigitSpec;
import org.bars4j.format.FormatSpec;
import org.bars4j.format.LinearBarcodeFormat;
import org.bars4j.format.MatrixBarcodeFormat;
import org.bars4j.render.RenderSpec;
import org.bars4j.symbol.SymbolKind;

/**
 * Unified entry point to generate any registered barcode format (1D or 2D).
 *
 * <pre>{@code
 * BufferedImage img = BarcodeGenerator.of("QRCODE").toImage("Bars4J");
 * String svg = BarcodeGenerator.of("EAN13").toSvg("789100031550");
 * }</pre>
 */
public final class BarcodeGenerator {

    private final BarcodeFormat format;
    private final RenderSpec renderSpec;

    private BarcodeGenerator(BarcodeFormat format, RenderSpec renderSpec) {
        this.format = format;
        this.renderSpec = renderSpec;
    }

    public static BarcodeGenerator of(String formatId) {
        BarcodeFormat format = BarcodeRegistry.getInstance().get(formatId);
        RenderSpec spec = format.spec().kind() == SymbolKind.MATRIX
                ? RenderSpec.matrixDefaults() : RenderSpec.linearDefaults();
        return new BarcodeGenerator(format, spec);
    }

    public BarcodeGenerator with(RenderSpec renderSpec) {
        return new BarcodeGenerator(format, renderSpec);
    }

    /**
     * Returns a generator with the external check-digit appending turned on or off. Only applies to
     * linear formats with an <em>optional</em> check digit (Interleaved 2 of 5, Standard/IATA/Matrix/
     * Datalogic 2 of 5, Code 11, MSI); EAN, UPC and ITF-14 keep their mandatory check digit
     * and reject {@code checkDigit=false} with an {@link IllegalArgumentException}.
     *
     * @throws IllegalArgumentException if the format has no external check digit at all, or its
     *                                  check digit is mandatory and {@code checkDigit} is false
     */
    public BarcodeGenerator withCheckDigit(boolean checkDigit) {
        if (format instanceof LinearBarcodeFormat linear) {
            return new BarcodeGenerator(linear.withCheckDigit(checkDigit), renderSpec);
        }
        throw new IllegalArgumentException(
                "Format " + format.spec().id() + " has no external check digit");
    }

    /**
     * Returns a generator whose linear format computes the external check digit with the given
     * spec — the building block for business layouts on a generic symbology: e.g. the FEBRABAN
     * boleto barcode is {@code BarcodeGenerator.of("INTERLEAVED2OF5")
     * .withCheckDigitSpec(CheckDigitSpec.positionalMod11(5)).withFixedLength(44)} with no
     * human-readable label. Matrix formats reject the call with an
     * {@link IllegalArgumentException}.
     *
     * @param checkDigitSpec the strategy, or {@code null} to use the encoder's own
     * @throws IllegalArgumentException when the format is not linear
     */
    public BarcodeGenerator withCheckDigitSpec(CheckDigitSpec checkDigitSpec) {
        if (format instanceof LinearBarcodeFormat linear) {
            return new BarcodeGenerator(linear.withCheckDigitSpec(checkDigitSpec), renderSpec);
        }
        throw new IllegalArgumentException(
                "Format " + format.spec().id() + " does not support a check-digit spec");
    }

    /**
     * Returns a generator whose linear format treats an input of exactly {@code fixedLength}
     * characters as a complete code (kept verbatim; the encoder validates it) and shorter input
     * as a payload that gets the check digit applied. {@code null} restores the encoder's own
     * length. Matrix formats reject the call with an {@link IllegalArgumentException}.
     *
     * @param fixedLength the complete length in characters, or {@code null} to derive it
     * @throws IllegalArgumentException when the format is not linear or the length is below 1
     */
    public BarcodeGenerator withFixedLength(Integer fixedLength) {
        if (format instanceof LinearBarcodeFormat linear) {
            return new BarcodeGenerator(linear.withFixedLength(fixedLength), renderSpec);
        }
        throw new IllegalArgumentException(
                "Format " + format.spec().id() + " does not support a fixed length");
    }

    /**
     * Returns a generator whose linear format draws (or suppresses) the human-readable label.
     * Business layouts like the boleto barcode print the linha digitável separately, so the
     * symbol carries no label. Matrix formats reject the call with an
     * {@link IllegalArgumentException}.
     *
     * @throws IllegalArgumentException when the format is not linear
     */
    public BarcodeGenerator withShowText(boolean showText) {
        if (format instanceof LinearBarcodeFormat linear) {
            return new BarcodeGenerator(linear.withShowText(showText), renderSpec);
        }
        throw new IllegalArgumentException(
                "Format " + format.spec().id() + " does not support a human-readable label");
    }

    /**
     * Returns a generator whose linear format includes the check digit in (or excludes it from)
     * the human-readable label. Matrix formats reject the call with an
     * {@link IllegalArgumentException}.
     *
     * @throws IllegalArgumentException when the format is not linear
     */
    public BarcodeGenerator withShowCheckDigit(boolean showCheckDigit) {
        if (format instanceof LinearBarcodeFormat linear) {
            return new BarcodeGenerator(linear.withShowCheckDigit(showCheckDigit), renderSpec);
        }
        throw new IllegalArgumentException(
                "Format " + format.spec().id() + " does not support a human-readable label");
    }

    /**
     * Returns a generator with the given byte-mode character set for the supported matrix formats
     * (QRCode, Aztec). QRCode resolves {@link org.bars4j.encode.matrix.QRCodeEncoder#AUTO_CHARSET}
     * per text; formats that do not support a charset (Data Matrix, PDF417) reject the call with an
     * {@link UnsupportedOperationException}.
     *
     * @throws UnsupportedOperationException when the format does not support a charset choice
     */
    public BarcodeGenerator withCharset(java.nio.charset.Charset charset) {
        if (format instanceof MatrixBarcodeFormat matrix) {
            return new BarcodeGenerator(matrix.withCharset(charset), renderSpec);
        }
        throw new UnsupportedOperationException(
                "Format " + format.spec().id() + " does not support a charset choice");
    }

    /**
     * Returns a generator with the given QRCode error correction level. Only applies to the QRCode
     * format; other formats reject the call with an {@link UnsupportedOperationException}.
     *
     * @throws UnsupportedOperationException when the format is not QRCode
     */
    public BarcodeGenerator withEcc(QrEccLevel ecc) {
        if (format instanceof MatrixBarcodeFormat matrix) {
            return new BarcodeGenerator(matrix.withEcc(ecc), renderSpec);
        }
        throw new UnsupportedOperationException(
                "Format " + format.spec().id() + " does not support an ECC level choice");
    }

    /**
     * Returns a generator whose linear symbols are drawn at the given print resolution: the pixel
     * width of one narrow module is computed from the DPI and the target x-dimension in
     * millimetres (rounded to an integer, no anti-aliasing). Matrix formats reject the call with
     * an {@link IllegalArgumentException} (use {@code moduleSize} in the {@link RenderSpec}).
     *
     * @throws IllegalArgumentException for non-positive arguments or a resulting module size
     *                                  outside the {@link RenderSpec} bounds
     */
    public BarcodeGenerator withResolution(int dpi, double xDimensionMm) {
        if (dpi <= 0 || xDimensionMm <= 0) {
            throw new IllegalArgumentException("dpi and xDimensionMm must be positive");
        }
        if (!(format instanceof LinearBarcodeFormat)) {
            throw new IllegalArgumentException("withResolution applies to linear formats only; use "
                    + "the RenderSpec moduleSize for matrix formats");
        }
        int barWidth = (int) Math.round(dpi * xDimensionMm / 25.4);
        if (barWidth < 1 || barWidth > RenderSpec.MAX_BAR_WIDTH) {
            throw new IllegalArgumentException("The resulting module size (" + barWidth + "px) is "
                    + "outside the supported range 1-" + RenderSpec.MAX_BAR_WIDTH);
        }
        return new BarcodeGenerator(format, new RenderSpec(barWidth, renderSpec.barHeight(),
                renderSpec.wideRatio(), renderSpec.moduleSize(), renderSpec.foreground(),
                renderSpec.background(), renderSpec.quietZone(), renderSpec.fontSize()));
    }

    /**
     * Renders the symbol to a PNG byte array with the given DPI stored in the image metadata (the
     * PNG {@code pHYs} chunk), so print pipelines pick up the physical size.
     *
     * @throws BarcodeException        when the text cannot be encoded
     * @throws java.io.IOException     when the image cannot be encoded
     */
    public byte[] toPng(String text, int dpi) throws BarcodeException, java.io.IOException {
        BufferedImage image = toImage(text);
        return org.bars4j.util.ImageUtil.encode(image, org.bars4j.util.ImageUtil.PNG, dpi, dpi);
    }

    public FormatSpec format() {
        return format.spec();
    }

    public BufferedImage toImage(String text) throws BarcodeException {
        return format.toImage(text, renderSpec);
    }

    public String toSvg(String text) throws BarcodeException {
        return format.toSvg(text, renderSpec);
    }

    /**
     * Returns an SVG snippet ready to be embedded inline in an HTML page, at its natural size.
     *
     * <pre>{@code
     * String html = BarcodeGenerator.of("EAN13").toHtml("789100031550");
     * // paste directly inside <body>...</body>
     * }</pre>
     */
    public String toHtml(String text) throws BarcodeException {
        return format.toHtml(text, renderSpec);
    }

    /**
     * Returns an SVG snippet ready to be embedded inline in an HTML page, sized to the given
     * display dimensions in pixels. The {@code viewBox} preserves the symbol geometry, so the
     * barcode scales proportionally.
     */
    public String toHtml(String text, int displayWidth, int displayHeight) throws BarcodeException {
        if (displayWidth <= 0 || displayHeight <= 0) {
            throw new IllegalArgumentException("displayWidth/displayHeight must be positive");
        }
        if (format instanceof LinearBarcodeFormat linear) {
            return linear.toHtml(text, renderSpec, displayWidth, displayHeight);
        }
        if (format instanceof MatrixBarcodeFormat matrix) {
            return matrix.toHtml(text, renderSpec, displayWidth, displayHeight);
        }
        return format.toHtml(text, renderSpec);
    }

    public String checkSum(String text) throws BarcodeException {
        return format.checkSum(text);
    }
}
