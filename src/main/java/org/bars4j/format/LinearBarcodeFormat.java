package org.bars4j.format;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;

import org.bars4j.encode.api.BarcodeException;
import org.bars4j.encode.api.InvalidSymbolException;
import org.bars4j.encode.api.LinearEncoder;
import org.bars4j.render.RenderSpec;
import org.bars4j.render.linear.LinearRenderer;
import org.bars4j.render.linear.LinearTextRenderer;
import org.bars4j.symbol.LinearSymbol;

/**
 * A linear (1D) format backed by the native encoder/renderer pipeline.
 *
 * <p>The provided {@link RenderSpec} supplies the bar/module and background colours, the quiet
 * zone width and the human-readable label font size for linear formats ({@code null} components
 * fall back to black on white, a quiet zone of 10 modules and a 14px label). Like the historical
 * facade they use their own per-format defaults for x-dimension, bar height and wide ratio, which
 * the spec does not override.
 */
public final class LinearBarcodeFormat implements BarcodeFormat {

    /** Smallest meaningful x-dimension. */
    public static final double MIN_XDIMENSION = 0.264583333;

    /**
     * Default upper bound for the user-supplied text length. Variable-length symbologies (Code 128,
     * Code 39, MSI, 2-of-5, ...) accept arbitrary input, so without a cap an untrusted request can
     * drive a multi-megabyte string into the encoder and exhaust memory/CPU (DoS).
     */
    public static final int DEFAULT_MAX_TEXT_LENGTH = 4_000;

    /** Upper bound applied by {@link #resolve} when {@link #withMaxTextLength} is not used. */
    private static int defaultMaxTextLength = DEFAULT_MAX_TEXT_LENGTH;


    /**
     * User-configurable options of a linear format.
     *
     * @param xDimensionMm  narrow bar width (x-dimension) in millimetres
     * @param barHeightMm   bar height in millimetres
     * @param wideRatio     wide-to-narrow ratio (only used by wide-ratio coded formats)
     * @param checkDigit    whether to append the computed check digit before encoding
     * @param showCheckDigit whether to include the check digit in the human readable label
     * @param showText      whether to draw the human readable label
     */
    public record LinearOptions(double xDimensionMm, double barHeightMm, double wideRatio,
                                boolean checkDigit, boolean showCheckDigit, boolean showText) {
    }

    private final LinearEncoder encoder;
    private final LinearRenderer renderer;
    private final LinearTextRenderer textRenderer;
    private final FormatSpec spec;

    private final double module;
    private final double barHeightMm;
    private final double wideToNarrow;
    private final int barHeight;
    private final int xdimension;
    private final boolean checkDigit;
    private final boolean showCheckDigit;
    private final boolean showText;

    /** Extra vertical space (px) reserved below the bars so the human-readable text does not overlap. */
    private final int textGap;

    /**
     * External check-digit strategy override. {@code null} means "derive from the encoder" (the
     * registered behaviour); a non-null spec replaces the encoder's computation entirely, which is
     * how business layouts (e.g. the FEBRABAN boleto DV) are configured on a generic symbology.
     */
    private final CheckDigitSpec checkDigitSpec;

    /**
     * Fixed complete-symbol length override, or {@code null} to derive it from the encoder. When
     * set, an input of exactly this length is treated as a complete code (kept verbatim and
     * validated by the encoder) and shorter input gets the check digit applied.
     */
    private final Integer fixedLength;

    public LinearBarcodeFormat(LinearEncoder encoder, LinearRenderer renderer, LinearTextRenderer textRenderer,
                               FormatSpec spec, double xDimension, double barHeightMm, double wideRatio,
                               boolean checkDigit, boolean showCheckDigit, boolean showText) {
        this(encoder, renderer, textRenderer, spec, xDimension, barHeightMm, wideRatio,
                checkDigit, showCheckDigit, showText, 0, null, null);
    }

    public LinearBarcodeFormat(LinearEncoder encoder, LinearRenderer renderer, LinearTextRenderer textRenderer,
                               FormatSpec spec, double xDimension, double barHeightMm, double wideRatio,
                               boolean checkDigit, boolean showCheckDigit, boolean showText, int textGap) {
        this(encoder, renderer, textRenderer, spec, xDimension, barHeightMm, wideRatio,
                checkDigit, showCheckDigit, showText, textGap, null, null);
    }

    private LinearBarcodeFormat(LinearEncoder encoder, LinearRenderer renderer, LinearTextRenderer textRenderer,
                                FormatSpec spec, double xDimension, double barHeightMm, double wideRatio,
                                boolean checkDigit, boolean showCheckDigit, boolean showText, int textGap,
                                CheckDigitSpec checkDigitSpec, Integer fixedLength) {
        this.encoder = encoder;
        this.renderer = renderer;
        this.textRenderer = textRenderer;
        this.spec = spec;
        this.module = xDimension;
        this.xdimension = Math.max((int) (xDimension / MIN_XDIMENSION), 1);
        this.barHeightMm = barHeightMm;
        this.barHeight = (int) Math.round(barHeightMm / MIN_XDIMENSION);
        this.wideToNarrow = wideRatio;
        this.checkDigit = checkDigit;
        this.showCheckDigit = showCheckDigit;
        this.showText = showText;
        this.textGap = textGap;
        this.checkDigitSpec = checkDigitSpec;
        this.fixedLength = fixedLength;
    }

    /** Returns the current configuration of this format. */
    public LinearOptions options() {
        return new LinearOptions(module, barHeightMm, wideToNarrow, checkDigit, showCheckDigit, showText);
    }

    /** Returns a copy of this format with the given options applied. */
    public LinearBarcodeFormat withOptions(LinearOptions options) {
        return new LinearBarcodeFormat(encoder, renderer, textRenderer, spec,
                options.xDimensionMm(), options.barHeightMm(), options.wideRatio(),
                options.checkDigit(), options.showCheckDigit(), options.showText(), textGap,
                checkDigitSpec, fixedLength);
    }

    /**
     * Returns a copy of this format with the external check-digit computation replaced by the
     * given spec. This is how a generic symbology supports a business layout: e.g. the FEBRABAN
     * boleto barcode is an Interleaved 2 of 5 with
     * {@code withCheckDigitSpec(CheckDigitSpec.positionalMod11(5))} and
     * {@code withFixedLength(44)}. A {@code null} spec restores the encoder's own strategy.
     *
     * <p>A spec can only replace an <em>optional</em> check digit that is turned on: formats with a
     * mandatory one (EAN, UPC, ITF-14) and formats without an external check digit (Code 39,
     * Codabar, or after {@code withCheckDigit(false)}) reject it instead of silently ignoring it.
     *
     * @param checkDigitSpec the strategy, or {@code null} to use the encoder's own
     * @throws IllegalArgumentException when the format's check digit is mandatory or turned off
     */
    public LinearBarcodeFormat withCheckDigitSpec(CheckDigitSpec checkDigitSpec) {
        if (checkDigitSpec != null && encoder.completeLength() >= 0) {
            throw new IllegalArgumentException("Format " + spec.id()
                    + " has a mandatory check digit: it cannot be replaced");
        }
        if (checkDigitSpec != null && !checkDigit) {
            throw new IllegalArgumentException("Format " + spec.id()
                    + " has no external check digit turned on: a check-digit spec would be ignored");
        }
        return new LinearBarcodeFormat(encoder, renderer, textRenderer, spec, module, barHeightMm,
                wideToNarrow, checkDigit, showCheckDigit, showText, textGap, checkDigitSpec, fixedLength);
    }

    /**
     * Returns a copy of this format with a fixed complete-symbol length. An input of exactly this
     * length is treated as a complete code (kept verbatim; the encoder validates it) and shorter
     * input gets the check digit applied. {@code null} restores the encoder's own length.
     *
     * @param fixedLength the complete length in characters, or {@code null} to derive it
     */
    public LinearBarcodeFormat withFixedLength(Integer fixedLength) {
        if (fixedLength != null && fixedLength < 1) {
            throw new IllegalArgumentException("fixedLength must be >= 1");
        }
        return new LinearBarcodeFormat(encoder, renderer, textRenderer, spec, module, barHeightMm,
                wideToNarrow, checkDigit, showCheckDigit, showText, textGap, checkDigitSpec, fixedLength);
    }

    /** The effective external check-digit strategy override ({@code null} when using the encoder's). */
    public CheckDigitSpec checkDigitSpec() {
        return checkDigitSpec;
    }

    /** The effective fixed complete length override ({@code null} when derived from the encoder). */
    public Integer fixedLength() {
        return fixedLength;
    }

    /**
     * Returns a copy of this format with the human-readable label drawn or suppressed. Business
     * layouts like the boleto barcode print the linha digitável separately, so the symbol carries
     * no label.
     */
    public LinearBarcodeFormat withShowText(boolean showText) {
        return new LinearBarcodeFormat(encoder, renderer, textRenderer, spec, module, barHeightMm,
                wideToNarrow, checkDigit, showCheckDigit, showText, textGap, checkDigitSpec, fixedLength);
    }

    /**
     * Returns a copy of this format with the check digit included in or excluded from the
     * human-readable label.
     */
    public LinearBarcodeFormat withShowCheckDigit(boolean showCheckDigit) {
        return new LinearBarcodeFormat(encoder, renderer, textRenderer, spec, module, barHeightMm,
                wideToNarrow, checkDigit, showCheckDigit, showText, textGap, checkDigitSpec, fixedLength);
    }

    /**
     * Returns a copy of this format with the external check-digit appending turned on or off.
     * Only formats with an <em>optional</em> check digit accept {@code false}: for the mandatory
     * ones (EAN, UPC, ITF-14) the check digit is part of the symbology's definition.
     *
     * @throws IllegalArgumentException when the format has no external check digit at all, or its
     *                                  check digit is mandatory and {@code checkDigit} is false
     */
    public LinearBarcodeFormat withCheckDigit(boolean checkDigit) {
        if (!checkDigit && this.checkDigit && encoder.completeLength() >= 0) {
            throw new IllegalArgumentException("Format " + spec.id()
                    + " has a mandatory check digit: it cannot be turned off");
        }
        if (!checkDigit && !this.checkDigit) {
            throw new IllegalArgumentException("Format " + spec.id()
                    + " has no external check digit to turn off");
        }
        if (checkDigit == this.checkDigit) {
            return this;
        }
        // Turning the check digit off also drops a format-level spec (it would otherwise be kept
        // but silently ignored).
        return new LinearBarcodeFormat(encoder, renderer, textRenderer, spec, module, barHeightMm,
                wideToNarrow, checkDigit, showCheckDigit, showText, textGap,
                checkDigit ? checkDigitSpec : null, fixedLength);
    }

    /** The effective text-length cap for this format. */
    public static int maxTextLength() {
        return defaultMaxTextLength;
    }

    /**
     * Overrides the global text-length cap (e.g. lowered for an internet-facing service, or raised
     * for a trusted batch job). Values below 1 are ignored.
     *
     * @param maxTextLength new maximum user-supplied text length
     */
    public static void setMaxTextLength(int maxTextLength) {
        if (maxTextLength >= 1) {
            defaultMaxTextLength = maxTextLength;
        }
    }

    /** Restores the default text-length cap. */
    public static void resetMaxTextLength() {
        defaultMaxTextLength = DEFAULT_MAX_TEXT_LENGTH;
    }

    @Override
    public String id() {
        return spec.id();
    }

    @Override
    public FormatSpec spec() {
        return spec;
    }

    /** Effective code (with check digit when applicable) and the text label to draw. */
    private String[] resolve(String text) throws BarcodeException {
        if (text == null || text.isEmpty()) {
            throw new InvalidSymbolException("[" + spec.id() + "] Invalid text length (0).");
        }
        // Leading/trailing whitespace almost always indicates a data-entry mistake and would
        // otherwise silently encode into the symbol; inner spaces stay valid where the format
        // accepts them.
        if (Character.isWhitespace(text.charAt(0))
                || Character.isWhitespace(text.charAt(text.length() - 1))) {
            throw new InvalidSymbolException("[" + spec.id()
                    + "] Text must not start or end with whitespace.");
        }
        if (text.length() > defaultMaxTextLength) {
            throw new InvalidSymbolException("[" + spec.id() + "] Text length (" + text.length()
                    + ") exceeds the maximum of " + defaultMaxTextLength + ".");
        }
        // An input longer than the fixed complete length can never be a payload (the check digit
        // only grows the code) nor a complete code: reject it outright.
        if (fixedLength != null && text.length() > fixedLength) {
            throw new InvalidSymbolException("[" + spec.id() + "] Invalid text length ("
                    + text.length() + "): at most " + fixedLength + " characters are required.");
        }
        String code = text;
        String label = text;
        if (checkDigit) {
            if (text.length() == effectiveCompleteLength()) {
                // The caller already supplied the complete code (payload + check digit): validate
                // it when the strategy is format-level (a generic encoder knows nothing about the
                // positional digit), otherwise keep it verbatim (the encoder validates).
                code = validateCompleteCode(text);
            } else if (checkDigitSpec != null) {
                // The format-level spec replaces the encoder's strategy (business layouts).
                code = checkDigitSpec.apply(text);
            } else {
                code = encoder.applyCheckDigit(text);
            }
            if (showCheckDigit) {
                label = code;
            }
        }
        // The fixed length applies to the complete code: a payload that is more than one check
        // value short (e.g. 41 digits for a 44-digit boleto) must not slip through.
        if (fixedLength != null && code.length() != fixedLength) {
            String hint = checkDigit && (checkDigitSpec == null || checkDigitSpec.present())
                    ? " (or " + (fixedLength - 1) + " without the check digit)" : "";
            throw new InvalidSymbolException("[" + spec.id() + "] Invalid text length (" + text.length()
                    + "): exactly " + fixedLength + " characters are required" + hint + ".");
        }
        return new String[]{code, label};
    }

    /**
     * Validates a complete code against the format-level check-digit spec (recomputing the digit
     * and rejecting a mismatch). Formats using the encoder's own strategy keep the code verbatim:
     * the encoder validated it during a previous apply or knows its own layout.
     */
    private String validateCompleteCode(String text) throws BarcodeException {
        if (checkDigitSpec == null || !checkDigitSpec.present()) {
            return text;
        }
        if (checkDigitSpec.positional()) {
            int pos = checkDigitSpec.position();
            String without = text.substring(0, pos - 1) + text.substring(pos);
            String expected = checkDigitSpec.compute(without);
            if (!text.substring(pos - 1, pos).equals(expected)) {
                throw new InvalidSymbolException("[" + spec.id() + "] Invalid check digit at position "
                        + pos + ": expected " + expected + " but was " + text.charAt(pos - 1) + ".");
            }
            return text;
        }
        // Appended digit: the last character must match the computed value.
        String payload = text.substring(0, text.length() - 1);
        String expected = checkDigitSpec.compute(payload);
        if (!text.substring(text.length() - 1).equals(expected)) {
            throw new InvalidSymbolException("[" + spec.id() + "] Invalid check digit: expected "
                    + expected + " but was " + text.charAt(text.length() - 1) + ".");
        }
        return text;
    }

    /**
     * The complete-symbol length used to tell a payload from a complete code: the
     * {@link #withFixedLength} override when set, otherwise the encoder's own.
     */
    private int effectiveCompleteLength() {
        return fixedLength != null ? fixedLength : encoder.completeLength();
    }

    /**
     * Builds the internal render spec from this format's geometry, taking the colours, quiet zone
     * and label font size from the user-provided spec when given ({@code null} components fall
     * back to black on white, a quiet zone of 10 and a 14px label). The geometry fields of the spec
     * (barWidth, barHeight, wideRatio) honour the user value when non-zero, falling back to the
     * format's registered geometry (the 0 sentinel).
     */
    private RenderSpec internalSpec(RenderSpec userSpec) {
        Color foreground = userSpec != null && userSpec.foreground() != null
                ? userSpec.foreground() : Color.BLACK;
        Color background = userSpec != null && userSpec.background() != null
                ? userSpec.background() : Color.WHITE;
        int quietZone = userSpec != null ? userSpec.quietZone() : RenderSpec.DEFAULT_QUIET_ZONE;
        int fontSize = userSpec != null ? userSpec.fontSize() : RenderSpec.DEFAULT_FONT_SIZE;
        int userBarWidth = userSpec != null && !userSpec.isDefaultBarWidth() ? userSpec.barWidth() : 1;
        int userBarHeight = userSpec != null && !userSpec.isDefaultBarHeight() ? userSpec.barHeight() : barHeight;
        double userWideRatio = userSpec != null && !userSpec.isDefaultWideRatio() ? userSpec.wideRatio() : wideToNarrow;
        return new RenderSpec(userBarWidth, userBarHeight, userWideRatio, 1, foreground, background, quietZone, fontSize);
    }

    @Override
    public BufferedImage toImage(String text, RenderSpec renderSpec) throws BarcodeException {
        String[] resolved = resolve(text);
        LinearSymbol symbol = encoder.encode(resolved[0]);
        RenderSpec internal = internalSpec(renderSpec);
        // A user barWidth acts as a pixel multiplier on the format's x-dimension (px per narrow
        // module); without it the format's registered geometry keeps the historical scale. The
        // calcTotalWidth/render calls already draw bars at barWidth pixels, so the canvas is the
        // unscaled layout at the barWidth resolution (no extra horizontal factor).
        double scale = module / MIN_XDIMENSION;
        int canvasHeight = internal.barHeight() + 8 + (showText ? textGap : 0);

        int unscaledWidth = renderer.calcTotalWidth(symbol, internal.barWidth(), internal.barHeight(),
                internal.wideRatio(), internal.quietZone());
        BufferedImage result = new BufferedImage(
                (int) (unscaledWidth * scale) + 1, canvasHeight,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g2d = result.createGraphics();
        g2d.setBackground(internal.background());
        g2d.setColor(internal.background());
        g2d.fillRect(0, 0, result.getWidth(), result.getHeight());
        g2d.dispose();

        if (Math.abs(scale - 1.0) < 1e-9) {
            // No horizontal scaling required: draw straight into the destination, avoiding an
            // intermediate full-size image and the drawRenderedImage transform pipeline.
            renderer.renderInto(result, 0, 4, symbol, internal);
        } else {
            BufferedImage img = renderer.toImage(symbol, internal);
            g2d = result.createGraphics();
            AffineTransform at = new AffineTransform(
                    scale, 0.0, 0.0, (double) internal.barHeight() / img.getHeight(), 0.0, 4.0);
            g2d.drawRenderedImage(img, at);
            g2d.dispose();
        }

        if (showText) {
            // The text slots use the fractional module width (the horizontal scale factor) so the
            // digits keep lining up with the guard bars when the canvas was scaled.
            textRenderer.paintText(result, resolved[1], scale, internal);
        }
        return result;
    }

    @Override
    public String toSvg(String text, RenderSpec renderSpec) throws BarcodeException {
        String[] resolved = resolve(text);
        LinearSymbol symbol = encoder.encode(resolved[0]);
        RenderSpec internal = internalSpec(renderSpec);

        // The SVG paths are drawn in barWidth=1 units; compute the canvas width with the same
        // unit so the document is not over-sized for x-dimensions above the minimum.
        int totalWidth = renderer.calcTotalWidth(symbol, 1, internal.barHeight(), internal.wideRatio(),
                internal.quietZone());
        int totalHeight = internal.barHeight() + 4;

        StringBuilder pcode = new StringBuilder(renderer.toSvg(symbol, internal));
        if (showText) {
            int textTop = internal.barHeight() + textGap;
            pcode.append(textRenderer.paintTextSvg(resolved[1], textTop, totalWidth, internal));
            totalHeight = textRenderer.calcTotalHeight(textTop, internal.fontSize());
        }

        String style = "<style>text{font-family: 'Courier New', monospace;font-size: "
                + internal.fontSize() + "px;}</style>";
        return SvgDocument.assemble(totalWidth, totalHeight, style, pcode.toString());
    }

    @Override
    public String toHtml(String text, RenderSpec renderSpec) throws BarcodeException {
        return toHtml(text, renderSpec, -1, -1);
    }

    /**
     * Renders the embeddable HTML snippet with an explicit display size
     * ({@code width}/{@code height} of -1 keeps the natural size).
     */
    public String toHtml(String text, RenderSpec renderSpec, int displayWidth, int displayHeight)
            throws BarcodeException {
        String[] resolved = resolve(text);
        LinearSymbol symbol = encoder.encode(resolved[0]);
        RenderSpec internal = internalSpec(renderSpec);

        // Same geometry as toSvg: the paths are drawn in barWidth=1 units and the human-readable
        // text sits below the bars.
        int totalWidth = renderer.calcTotalWidth(symbol, 1, internal.barHeight(), internal.wideRatio(),
                internal.quietZone());
        int totalHeight = internal.barHeight() + 4;

        StringBuilder pcode = new StringBuilder(renderer.toSvg(symbol, internal));
        if (showText) {
            int textTop = internal.barHeight() + textGap;
            pcode.append(textRenderer.paintTextSvg(resolved[1], textTop, totalWidth, internal));
            totalHeight = textRenderer.calcTotalHeight(textTop, internal.fontSize());
        }

        return HtmlSnippet.assemble(totalWidth, totalHeight, displayWidth, displayHeight,
                internal, spec.displayName() + " " + resolved[1], pcode.toString());
    }

    @Override
    public String checkSum(String text) throws BarcodeException {
        if (checkDigitSpec != null) {
            return checkDigitSpec.compute(text);
        }
        return encoder.computeCheckSum(text);
    }
}
