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

    public LinearBarcodeFormat(LinearEncoder encoder, LinearRenderer renderer, LinearTextRenderer textRenderer,
                               FormatSpec spec, double xDimension, double barHeightMm, double wideRatio,
                               boolean checkDigit, boolean showCheckDigit, boolean showText) {
        this(encoder, renderer, textRenderer, spec, xDimension, barHeightMm, wideRatio,
                checkDigit, showCheckDigit, showText, 0);
    }

    public LinearBarcodeFormat(LinearEncoder encoder, LinearRenderer renderer, LinearTextRenderer textRenderer,
                               FormatSpec spec, double xDimension, double barHeightMm, double wideRatio,
                               boolean checkDigit, boolean showCheckDigit, boolean showText, int textGap) {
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
    }

    /** Returns the current configuration of this format. */
    public LinearOptions options() {
        return new LinearOptions(module, barHeightMm, wideToNarrow, checkDigit, showCheckDigit, showText);
    }

    /** Returns a copy of this format with the given options applied. */
    public LinearBarcodeFormat withOptions(LinearOptions options) {
        return new LinearBarcodeFormat(encoder, renderer, textRenderer, spec,
                options.xDimensionMm(), options.barHeightMm(), options.wideRatio(),
                options.checkDigit(), options.showCheckDigit(), options.showText(), textGap);
    }

    /**
     * Returns a copy of this format with the external check-digit appending turned on or off.
     * Only formats with an <em>optional</em> check digit accept {@code false}: for the mandatory
     * ones (EAN, UPC, ITF-14, BOLETO) the check digit is part of the symbology's definition.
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
        LinearOptions o = options();
        return withOptions(new LinearOptions(o.xDimensionMm(), o.barHeightMm(), o.wideRatio(),
                checkDigit, o.showCheckDigit(), o.showText()));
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
        String code = text;
        String label = text;
        if (checkDigit) {
            if (text.length() == encoder.completeLength()) {
                // The caller already supplied the complete code (payload + check digit): keep it
                // verbatim. The encoder validates the check digit and rejects a wrong one.
                code = text;
            } else {
                code = encoder.applyCheckDigit(text);
            }
            if (showCheckDigit) {
                label = code;
            }
        }
        return new String[]{code, label};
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
        return encoder.computeCheckSum(text);
    }
}
