import type { MatrixEncoder } from "../encode/api/matrix-encoder.ts";
import { InvalidSymbolException } from "../encode/api/invalid-symbol-exception.ts";
import type { BarcodeRenderer } from "../render/barcode-renderer.ts";
import type { RasterImage } from "../render/raster-image.ts";
import type { RenderSpec } from "../render/render-spec.ts";
import { isDefaultModuleSize } from "../render/render-spec.ts";
import type { MatrixSymbol } from "../symbol/matrix-symbol.ts";
import type { BarcodeFormat } from "./barcode-format.ts";
import type { FormatSpec } from "./format-spec.ts";
import { htmlSnippet } from "./html-snippet.ts";

/**
 * A matrix (2D) format backed by the symbol/renderer pipeline (e.g. QRCode).
 *
 * Port of {@code org.bars4j.format.MatrixBarcodeFormat}.
 */
export class MatrixBarcodeFormat implements BarcodeFormat {
  private readonly encoder: MatrixEncoder;
  private readonly renderer: BarcodeRenderer;
  private readonly specValue: FormatSpec;

  constructor(encoder: MatrixEncoder, renderer: BarcodeRenderer, spec: FormatSpec) {
    this.encoder = encoder;
    this.renderer = renderer;
    this.specValue = spec;
  }

  id(): string {
    return this.specValue.id;
  }

  spec(): FormatSpec {
    return this.specValue;
  }

  toImage(text: string, renderSpec: RenderSpec): RasterImage {
    return this.renderer.toImage(this.encoder.encode(this.validated(text)), renderSpec);
  }

  toSvg(text: string, renderSpec: RenderSpec): string {
    const symbol: MatrixSymbol = this.encoder.encode(this.validated(text));
    const fragment = this.renderer.toSvg(symbol, renderSpec);
    // Width and height are computed separately: not every matrix symbol is square (PDF417 is
    // rectangular), and a square canvas would letterbox the symbol with dead space.
    const moduleSize = canvasModuleSize(renderSpec);
    const width = (symbol.widthInModules() + 2 * symbol.quietZone()) * moduleSize;
    const height = (symbol.heightInModules() + 2 * symbol.quietZone()) * moduleSize;
    // Document assembly mirrors the Java SvgDocument: XML prologue, fixed canvas (no viewBox)
    // and the inline-SVG fallback text.
    return `<?xml version="1.0" encoding="UTF-8" standalone="no" ?>\n`
      + `<!-- Created with Bars4J -->\n`
      + `<svg xmlns="http://www.w3.org/2000/svg" version="1.2" width="${width}" height="${height}"`
      + ` preserveAspectRatio="xMidYMid meet">`
      + fragment
      + `Sorry, your browser does not support inline SVG.</svg>`;
  }

  /**
   * Renders the embeddable HTML snippet at its natural size
   * ({@code width}/{@code height} of -1 keeps the natural size).
   */
  toHtml(text: string, renderSpec: RenderSpec): string;

  /**
   * Renders the embeddable HTML snippet with an explicit display size. The {@code viewBox}
   * keeps the natural geometry so the symbol scales proportionally.
   */
  toHtml(text: string, renderSpec: RenderSpec, displayWidth: number, displayHeight: number): string;

  toHtml(text: string, renderSpec: RenderSpec, displayWidth = -1, displayHeight = -1): string {
    const symbol: MatrixSymbol = this.encoder.encode(this.validated(text));
    const fragment = this.renderer.toSvg(symbol, renderSpec);
    // Width and height are computed separately: not every matrix symbol is square (PDF417 is
    // rectangular), and a square canvas would letterbox the symbol with dead space.
    const moduleSize = canvasModuleSize(renderSpec);
    const width = (symbol.widthInModules() + 2 * symbol.quietZone()) * moduleSize;
    const height = (symbol.heightInModules() + 2 * symbol.quietZone()) * moduleSize;
    return htmlSnippet(width, height, displayWidth, displayHeight,
      this.specValue.displayName + " " + text, fragment);
  }

  checkSum(text: string): string {
    return this.encoder.computeCheckSum(text);
  }

  /**
   * Leading/trailing whitespace almost always indicates a data-entry mistake and would otherwise
   * silently encode into the symbol; inner spaces stay valid where the format accepts them.
   */
  private validated(text: string): string {
    if (text != null && text.length > 0
        && (/\s/.test(text.charAt(0)) || /\s/.test(text.charAt(text.length - 1)))) {
      throw new InvalidSymbolException(`[${this.specValue.id}] Text must not start or end with whitespace.`);
    }
    return text;
  }
}

/**
 * The pixel size of one module for canvas computation: the spec value, or the historical
 * default of 4 when the spec uses the 0 sentinel ("use the format's geometry").
 */
function canvasModuleSize(renderSpec: RenderSpec): number {
  return isDefaultModuleSize(renderSpec) ? 4 : renderSpec.moduleSize;
}
