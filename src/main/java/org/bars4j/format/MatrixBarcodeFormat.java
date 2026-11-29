package org.bars4j.format;

import java.awt.image.BufferedImage;

import org.bars4j.encode.api.BarcodeException;
import org.bars4j.encode.api.InvalidSymbolException;
import org.bars4j.encode.api.MatrixEncoder;
import org.bars4j.encode.api.QrEccLevel;
import org.bars4j.render.BarcodeRenderer;
import org.bars4j.render.RenderSpec;
import org.bars4j.symbol.MatrixSymbol;

/**
 * A matrix (2D) format backed by the new symbol/renderer pipeline (e.g. QRCode).
 */
public final class MatrixBarcodeFormat implements BarcodeFormat {

    private final MatrixEncoder encoder;
    private final BarcodeRenderer renderer;
    private final FormatSpec spec;

    public MatrixBarcodeFormat(MatrixEncoder encoder, BarcodeRenderer renderer, FormatSpec spec) {
        this.encoder = encoder;
        this.renderer = renderer;
        this.spec = spec;
    }

    /**
     * Returns a copy of this format whose encoder uses the given character set. Supported by the
     * encoders that understand a charset (QRCode, Aztec); the others reject the call with an
     * {@link UnsupportedOperationException} (a checked exception would be wrong here: not
     * rendering, a configuration error).
     */
    public MatrixBarcodeFormat withCharset(java.nio.charset.Charset charset) {
        return withEncoder(e -> e.withCharset(charset));
    }

    /**
     * Returns a copy of this format whose encoder uses the given QRCode error correction level.
     * Only the QRCode encoder supports it; the others reject the call with an
     * {@link UnsupportedOperationException}.
     */
    public MatrixBarcodeFormat withEcc(QrEccLevel ecc) {
        return withEncoder(e -> e.withEcc(ecc));
    }

    /** Applies the encoder transformation, rejecting encoders without the corresponding option. */
    private MatrixBarcodeFormat withEncoder(java.util.function.UnaryOperator<MatrixEncoder> transform) {
        return new MatrixBarcodeFormat(transform.apply(encoder), renderer, spec);
    }

    @Override
    public String id() {
        return spec.id();
    }

    @Override
    public FormatSpec spec() {
        return spec;
    }

    /**
     * Input validation shared by every matrix format: leading/trailing whitespace almost always
     * indicates a data-entry mistake and would otherwise silently encode into the symbol; inner
     * spaces stay valid where the format accepts them.
     */
    private String validated(String text, String id) throws InvalidSymbolException {
        if (text != null && !text.isEmpty()
                && (Character.isWhitespace(text.charAt(0))
                    || Character.isWhitespace(text.charAt(text.length() - 1)))) {
            throw new InvalidSymbolException("[" + id + "] Text must not start or end with whitespace.");
        }
        return text;
    }

    /**
     * The pixel size of one module for canvas computation: the spec value, or the historical
     * default of 4 when the spec uses the 0 sentinel ("use the format's geometry").
     */
    private static int canvasModuleSize(RenderSpec renderSpec) {
        return renderSpec.moduleSize() > 0 ? renderSpec.moduleSize() : 4;
    }

    @Override
    public BufferedImage toImage(String text, RenderSpec renderSpec) throws BarcodeException {
        return renderer.toImage(encoder.encode(validated(text, spec.id())), renderSpec);
    }

    @Override
    public String toSvg(String text, RenderSpec renderSpec) throws BarcodeException {
        MatrixSymbol symbol = encoder.encode(validated(text, spec.id()));
        String fragment = renderer.toSvg(symbol, renderSpec);
        // Width and height are computed separately: not every matrix symbol is square (PDF417 is
        // rectangular), and a square canvas would letterbox the symbol with dead space.
        int moduleSize = canvasModuleSize(renderSpec);
        int width = (symbol.widthInModules() + 2 * symbol.quietZone()) * moduleSize;
        int height = (symbol.heightInModules() + 2 * symbol.quietZone()) * moduleSize;
        return SvgDocument.assemble(width, height, null, fragment);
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
        MatrixSymbol symbol = encoder.encode(validated(text, spec.id()));
        String fragment = renderer.toSvg(symbol, renderSpec);
        // Width and height are computed separately: not every matrix symbol is square (PDF417 is
        // rectangular), and a square canvas would letterbox the symbol with dead space.
        int moduleSize = canvasModuleSize(renderSpec);
        int width = (symbol.widthInModules() + 2 * symbol.quietZone()) * moduleSize;
        int height = (symbol.heightInModules() + 2 * symbol.quietZone()) * moduleSize;
        return HtmlSnippet.assemble(width, height, displayWidth, displayHeight,
                renderSpec, spec.displayName() + " " + text, fragment);
    }

    @Override
    public String checkSum(String text) throws BarcodeException {
        return encoder.computeCheckSum(text);
    }
}
