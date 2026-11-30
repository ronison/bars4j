import { applyCheckDigit, completeLength, type LinearEncoder } from "../encode/api/barcode-encoder.ts";
import { CheckDigitSpec } from "./check-digit-spec.ts";
import { InvalidSymbolException } from "../encode/api/invalid-symbol-exception.ts";
import type { LinearRenderer } from "../render/linear/linear-renderer.ts";
import type { LinearTextRenderer } from "../render/linear/linear-text-renderer.ts";
import {
  createRasterImage,
  drawScaled,
  parseArgb,
  type RasterImage,
} from "../render/raster-image.ts";
import { renderSpec, isDefaultBarWidth, isDefaultBarHeight, isDefaultWideRatio, type RenderSpec } from "../render/render-spec.ts";
import type { LinearSymbol } from "../symbol/linear-symbol.ts";
import type { BarcodeFormat } from "./barcode-format.ts";
import type { FormatSpec } from "./format-spec.ts";
import { htmlSnippet } from "./html-snippet.ts";

/** Smallest meaningful x-dimension (mirrors the legacy {@code Barcode.MIN_XDIMENSION}). */
export const MIN_XDIMENSION = 0.264583333;

/**
 * Default upper bound for the user-supplied text length. Variable-length symbologies (Code 128,
 * Code 39, MSI, 2-of-5, ...) accept arbitrary input, so without a cap an untrusted request can
 * drive a multi-megabyte string into the encoder and exhaust memory/CPU (DoS).
 */
export const DEFAULT_MAX_TEXT_LENGTH = 4_000;

let maxTextLengthValue = DEFAULT_MAX_TEXT_LENGTH;

/** The effective text-length cap. */
export function maxTextLength(): number {
  return maxTextLengthValue;
}

/**
 * Overrides the global text-length cap (e.g. lowered for an internet-facing service, or raised
 * for a trusted batch job). Values below 1 are ignored.
 */
export function setMaxTextLength(value: number): void {
  if (Number.isInteger(value) && value >= 1) {
    maxTextLengthValue = value;
  }
}

/** Restores the default text-length cap. */
export function resetMaxTextLength(): void {
  maxTextLengthValue = DEFAULT_MAX_TEXT_LENGTH;
}

/** Mirrors {@code Character.isWhitespace} for the characters relevant to barcode input. */
function isWhitespace(c: string): boolean {
  return /\s/.test(c);
}

const FONT_SIZE = 14;

/**
 * User-configurable options of a linear format. All values map to the legacy facade attributes.
 */
export interface LinearOptions {
  /** Narrow bar width (x-dimension) in millimetres. */
  readonly xDimensionMm: number;
  /** Bar height in millimetres. */
  readonly barHeightMm: number;
  /** Wide-to-narrow ratio (only used by wide-ratio coded formats). */
  readonly wideRatio: number;
  /** Whether to append the computed check digit before encoding. */
  readonly checkDigit: boolean;
  /** Whether to include the check digit in the human readable label. */
  readonly showCheckDigit: boolean;
  /** Whether to draw the human readable label. */
  readonly showText: boolean;
}

/**
 * A linear (1D) format backed by the native encoder/renderer pipeline.
 *
 * <p>Reproduces the legacy {@code org.bars4j.Barcode} assembly (check-digit handling, quiet zone,
 * x-dimension scaling, margins and human-readable text) for SVG output.
 *
 * Port of {@code org.bars4j.format.LinearBarcodeFormat}.
 */
export class LinearBarcodeFormat implements BarcodeFormat {
  private readonly encoder: LinearEncoder;
  private readonly renderer: LinearRenderer;
  private readonly textRenderer: LinearTextRenderer;
  private readonly specValue: FormatSpec;

  private readonly module: number;
  private readonly barHeightMmValue: number;
  private readonly wideToNarrow: number;
  private readonly barHeightValue: number;
  private readonly xdimension: number;
  private readonly checkDigitFlag: boolean;
  private readonly showCheckDigitFlag: boolean;
  private readonly showTextFlag: boolean;

  /** Extra vertical space (px) reserved below the bars so the human-readable text does not overlap. */
  private readonly textGap: number;

  /**
   * External check-digit strategy override. {@code null}/undefined means "derive from the
   * encoder" (the registered behaviour); a non-null spec replaces the encoder's computation
   * entirely, which is how business layouts (e.g. the FEBRABAN boleto DV) are configured on a
   * generic symbology.
   */
  private readonly checkDigitSpec: CheckDigitSpec | null;

  /**
   * Fixed complete-symbol length override, or {@code null}/undefined to derive it from the
   * encoder. When set, an input of exactly this length is treated as a complete code (kept
   * verbatim and validated) and shorter input gets the check digit applied.
   */
  private readonly fixedLength: number | null;

  constructor(
    encoder: LinearEncoder,
    renderer: LinearRenderer,
    textRenderer: LinearTextRenderer,
    spec: FormatSpec,
    xDimension: number,
    barHeightMm: number,
    wideRatio: number,
    checkDigit: boolean,
    showCheckDigit: boolean,
    showText: boolean,
    textGap = 0,
    checkDigitSpec: CheckDigitSpec | null = null,
    fixedLength: number | null = null,
  ) {
    this.encoder = encoder;
    this.renderer = renderer;
    this.textRenderer = textRenderer;
    this.specValue = spec;
    this.module = xDimension;
    this.xdimension = Math.max(Math.trunc(xDimension / MIN_XDIMENSION), 1);
    this.barHeightMmValue = barHeightMm;
    this.barHeightValue = Math.round(barHeightMm / MIN_XDIMENSION);
    this.wideToNarrow = wideRatio;
    this.checkDigitFlag = checkDigit;
    this.showCheckDigitFlag = showCheckDigit;
    this.showTextFlag = showText;
    this.textGap = textGap;
    this.checkDigitSpec = checkDigitSpec;
    this.fixedLength = fixedLength;
  }

  /** Returns the current configuration of this format. */
  options(): LinearOptions {
    return {
      xDimensionMm: this.module,
      barHeightMm: this.barHeightMmValue,
      wideRatio: this.wideToNarrow,
      checkDigit: this.checkDigitFlag,
      showCheckDigit: this.showCheckDigitFlag,
      showText: this.showTextFlag,
    };
  }

  /** Returns a copy of this format with the given options applied. */
  withOptions(options: LinearOptions): LinearBarcodeFormat {
    return new LinearBarcodeFormat(
      this.encoder,
      this.renderer,
      this.textRenderer,
      this.specValue,
      options.xDimensionMm,
      options.barHeightMm,
      options.wideRatio,
      options.checkDigit,
      options.showCheckDigit,
      options.showText,
      this.textGap,
      this.checkDigitSpec,
      this.fixedLength,
    );
  }

  /**
   * Returns a copy of this format with the external check-digit computation replaced by the
   * given spec — the building block for business layouts on a generic symbology: e.g. the
   * FEBRABAN boleto barcode is an Interleaved 2 of 5 with
   * `withCheckDigitSpec(CheckDigitSpec.positionalMod11(5))` and `withFixedLength(44)`. A
   * {@code null} spec restores the encoder's own strategy.
   */
  withCheckDigitSpec(checkDigitSpec: CheckDigitSpec | null): LinearBarcodeFormat {
    if (checkDigitSpec != null && completeLength(this.encoder) >= 0) {
      throw new Error(`Format ${this.specValue.id} has a mandatory check digit: it cannot be replaced`);
    }
    if (checkDigitSpec != null && !this.checkDigitFlag) {
      throw new Error(`Format ${this.specValue.id} has no external check digit turned on: a check-digit spec would be ignored`);
    }
    return new LinearBarcodeFormat(this.encoder, this.renderer, this.textRenderer, this.specValue,
      this.module, this.barHeightMmValue, this.wideToNarrow, this.checkDigitFlag,
      this.showCheckDigitFlag, this.showTextFlag, this.textGap, checkDigitSpec, this.fixedLength);
  }

  /**
   * Returns a copy of this format with a fixed complete-symbol length. An input of exactly this
   * length is treated as a complete code (kept verbatim; validated) and shorter input gets the
   * check digit applied. {@code null} restores the encoder's own length.
   */
  withFixedLength(fixedLength: number | null): LinearBarcodeFormat {
    if (fixedLength != null && fixedLength < 1) {
      throw new Error("fixedLength must be >= 1");
    }
    return new LinearBarcodeFormat(this.encoder, this.renderer, this.textRenderer, this.specValue,
      this.module, this.barHeightMmValue, this.wideToNarrow, this.checkDigitFlag,
      this.showCheckDigitFlag, this.showTextFlag, this.textGap, this.checkDigitSpec, fixedLength);
  }

  /**
   * Returns a copy of this format with the human-readable label drawn or suppressed. Business
   * layouts like the boleto barcode print the linha digitável separately, so the symbol carries
   * no label.
   */
  withShowText(showText: boolean): LinearBarcodeFormat {
    return new LinearBarcodeFormat(this.encoder, this.renderer, this.textRenderer, this.specValue,
      this.module, this.barHeightMmValue, this.wideToNarrow, this.checkDigitFlag,
      this.showCheckDigitFlag, showText, this.textGap, this.checkDigitSpec, this.fixedLength);
  }

  /**
   * Returns a copy of this format with the check digit included in or excluded from the
   * human-readable label.
   */
  withShowCheckDigit(showCheckDigit: boolean): LinearBarcodeFormat {
    return new LinearBarcodeFormat(this.encoder, this.renderer, this.textRenderer, this.specValue,
      this.module, this.barHeightMmValue, this.wideToNarrow, this.checkDigitFlag,
      showCheckDigit, this.showTextFlag, this.textGap, this.checkDigitSpec, this.fixedLength);
  }

  /** The effective external check-digit strategy override ({@code null} when using the encoder's). */
  checkDigitSpecOverride(): CheckDigitSpec | null {
    return this.checkDigitSpec;
  }

  /** The effective fixed complete length override ({@code null} when derived from the encoder). */
  fixedLengthValue(): number | null {
    return this.fixedLength;
  }

  /**
   * Returns a copy of this format with the external check-digit appending turned on or off.
   * Only formats with an <em>optional</em> check digit accept {@code false}: for the mandatory
   * ones (EAN, UPC, ITF-14, BOLETO) the check digit is part of the symbology's definition.
   *
   * @throws Error when the format has no external check digit at all, or its check digit is
   *               mandatory and {@code checkDigit} is false
   */
  withCheckDigit(checkDigit: boolean): LinearBarcodeFormat {
    if (!checkDigit && this.checkDigitFlag && completeLength(this.encoder) >= 0) {
      throw new Error(`Format ${this.specValue.id} has a mandatory check digit: it cannot be turned off`);
    }
    if (!checkDigit && !this.checkDigitFlag) {
      throw new Error(`Format ${this.specValue.id} has no external check digit to turn off`);
    }
    if (checkDigit === this.checkDigitFlag) {
      return this;
    }
    // Turning the check digit off also drops a format-level spec (it would be silently ignored).
    return new LinearBarcodeFormat(this.encoder, this.renderer, this.textRenderer, this.specValue,
      this.module, this.barHeightMmValue, this.wideToNarrow, checkDigit,
      this.showCheckDigitFlag, this.showTextFlag, this.textGap,
      checkDigit ? this.checkDigitSpec : null, this.fixedLength);
  }

  id(): string {
    return this.specValue.id;
  }

  spec(): FormatSpec {
    return this.specValue;
  }

  /** Effective code (with check digit when applicable) and the text label to draw. */
  private resolve(text: string): [string, string] {
    if (text == null || text.length === 0) {
      throw new InvalidSymbolException(`[${this.specValue.id}] Invalid text length (0).`);
    }
    // Leading/trailing whitespace almost always indicates a data-entry mistake and would
    // otherwise silently encode into the symbol; inner spaces stay valid where the format
    // accepts them.
    if (isWhitespace(text.charAt(0)) || isWhitespace(text.charAt(text.length - 1))) {
      throw new InvalidSymbolException(`[${this.specValue.id}] Text must not start or end with whitespace.`);
    }
    if (text.length > maxTextLengthValue) {
      throw new InvalidSymbolException(
        `[${this.specValue.id}] Text length (${text.length}) exceeds the maximum of ${maxTextLengthValue}.`,
      );
    }
    // An input longer than the fixed complete length can never be a payload (the check digit
    // only grows the code) nor a complete code: reject it outright.
    if (this.fixedLength != null && text.length > this.fixedLength) {
      throw new InvalidSymbolException(
        `[${this.specValue.id}] Invalid text length (${text.length}): at most ${this.fixedLength} characters are required.`,
      );
    }
    let code = text;
    let label = text;
    if (this.checkDigitFlag) {
      if (text.length === this.effectiveCompleteLength()) {
        // The caller already supplied the complete code (payload + check digit): validate it
        // when the strategy is format-level (a generic encoder knows nothing about the
        // positional digit), otherwise keep it verbatim (the encoder validates).
        code = this.validateCompleteCode(text);
      } else if (this.checkDigitSpec != null) {
        // The format-level spec replaces the encoder's strategy (business layouts).
        code = this.checkDigitSpec.apply(text);
      } else {
        code = applyCheckDigit(this.encoder, text);
      }
      if (this.showCheckDigitFlag) {
        label = code;
      }
    }
    // The fixed length applies to the complete code: a payload that is more than one check value
    // short (e.g. 41 digits for a 44-digit boleto) must not slip through.
    if (this.fixedLength != null && code.length !== this.fixedLength) {
      const hint = this.checkDigitFlag && (this.checkDigitSpec == null || this.checkDigitSpec.present())
        ? ` (or ${this.fixedLength - 1} without the check digit)` : "";
      throw new InvalidSymbolException(
        `[${this.specValue.id}] Invalid text length (${text.length}): exactly ${this.fixedLength} characters are required${hint}.`,
      );
    }
    return [code, label];
  }

  /**
   * Validates a complete code against the format-level check-digit spec (recomputing the digit
   * and rejecting a mismatch). Formats using the encoder's own strategy keep the code verbatim:
   * the encoder validated it during a previous apply or knows its own layout.
   */
  private validateCompleteCode(text: string): string {
    if (this.checkDigitSpec == null || !this.checkDigitSpec.present()) {
      return text;
    }
    if (this.checkDigitSpec.positional()) {
      const pos = this.checkDigitSpec.position1();
      const without = text.substring(0, pos - 1) + text.substring(pos);
      const expected = this.checkDigitSpec.compute(without);
      if (text.substring(pos - 1, pos) !== expected) {
        throw new InvalidSymbolException(`[${this.specValue.id}] Invalid check digit at position ${pos}: expected ${expected} but was ${text.charAt(pos - 1)}.`);
      }
      return text;
    }
    // Appended digit: the last character must match the computed value.
    const payload = text.substring(0, text.length - 1);
    const expected = this.checkDigitSpec.compute(payload);
    if (text.substring(text.length - 1) !== expected) {
      throw new InvalidSymbolException(`[${this.specValue.id}] Invalid check digit: expected ${expected} but was ${text.charAt(text.length - 1)}.`);
    }
    return text;
  }

  /**
   * The complete-symbol length used to tell a payload from a complete code: the
   * {@link withFixedLength} override when set, otherwise the encoder's own.
   */
  private effectiveCompleteLength(): number {
    return this.fixedLength != null ? this.fixedLength : completeLength(this.encoder);
  }

  /**
   * Builds the internal render spec from this format's geometry, taking the colours from the
   * user-provided spec when given. The geometry fields of the spec (barWidth, barHeight,
   * wideRatio) honour the user value when non-zero, falling back to the format's registered
   * geometry (the 0 sentinel) — port of the Java {@code internalSpec(RenderSpec)}.
   */
  private internalSpec(userSpec?: RenderSpec): RenderSpec {
    const foreground = userSpec?.foreground ?? "#000000";
    const background = userSpec?.background ?? "#ffffff";
    const userBarWidth = userSpec && !isDefaultBarWidth(userSpec) ? userSpec.barWidth : 1;
    const userBarHeight = userSpec && !isDefaultBarHeight(userSpec) ? userSpec.barHeight : this.barHeightValue;
    const userWideRatio = userSpec && !isDefaultWideRatio(userSpec) ? userSpec.wideRatio : this.wideToNarrow;
    return renderSpec(userBarWidth, userBarHeight, userWideRatio, 1, foreground, background);
  }

  toImage(text: string, userSpec?: RenderSpec): RasterImage {
    const [code, label] = this.resolve(text);
    const symbol: LinearSymbol = this.encoder.encode(code);
    const internal = this.internalSpec(userSpec);
    const scale = this.module / MIN_XDIMENSION;

    const unscaledWidth = this.renderer.calcTotalWidth(
      symbol,
      internal.barWidth,
      internal.barHeight,
      internal.wideRatio,
    );
    const width = Math.trunc(unscaledWidth * scale) + 1;
    const height = this.barHeightValue + 8 + (this.showTextFlag ? this.textGap : 0);
    const image = createRasterImage(width, height, parseArgb(internal.background));

    if (Math.abs(scale - 1.0) < 1e-9) {
      // No horizontal scaling required: draw straight into the destination.
      this.renderer.renderInto(image, 0, 4, symbol, internal);
    } else {
      const unscaled = this.renderer.toImage(symbol, internal);
      drawScaled(image, unscaled, scale, this.barHeightValue / unscaled.height, 0, 4);
    }

    if (this.showTextFlag) {
      // Prefer the colour-aware variant when the renderer provides it.
      const colourAware = this.textRenderer as LinearTextRenderer & {
        paintTextWithSpec?: (img: RasterImage, t: string, w: number, s: RenderSpec) => void;
      };
      if (typeof colourAware.paintTextWithSpec === "function") {
        colourAware.paintTextWithSpec(image, label, 1, internal);
      } else {
        this.textRenderer.paintText(image, label, 1);
      }
    }
    return image;
  }

  toSvg(text: string, userSpec?: RenderSpec): string {
    const [code, label] = this.resolve(text);
    const symbol: LinearSymbol = this.encoder.encode(code);

    // The SVG paths are drawn in barWidth=1 units; compute the canvas width with the same
    // unit so the document is not over-sized for x-dimensions above the minimum.
    const totalWidth = this.renderer.calcTotalWidth(symbol, 1, this.barHeightValue, this.wideToNarrow);
    let totalHeight = this.barHeightValue + 4;

    let pcode = this.renderer.toSvg(symbol, this.internalSpec(userSpec));
    if (this.showTextFlag) {
      const textTop = this.barHeightValue + this.textGap;
      // Prefer the colour-aware variant when the renderer provides it.
      const colourAware = this.textRenderer as LinearTextRenderer & {
        paintTextSvgWithSpec?: (t: string, h: number, w: number, s: RenderSpec) => string;
      };
      if (typeof colourAware.paintTextSvgWithSpec === "function") {
        pcode += colourAware.paintTextSvgWithSpec(label, textTop, totalWidth, this.internalSpec(userSpec));
      } else {
        pcode += this.textRenderer.paintTextSvg(label, textTop, totalWidth);
      }
      totalHeight = this.textRenderer.calcTotalHeight(textTop, FONT_SIZE);
    }

    let res = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"no\" ?>\n"
      + "<!-- Created with Bars4J -->\n"
      + "<svg xmlns=\"http://www.w3.org/2000/svg\" version=\"1.2\" width=\"";
    res += String(totalWidth);
    res += "\" height=\"";
    res += String(totalHeight);
    // A previous version emitted the canvas size as the preserveAspectRatio alignment
    // ("x226Y78 meet"), which is not a valid SVG value; xMidYMid is the spec-correct
    // centred alignment.
    res += "\" preserveAspectRatio=\"xMidYMid meet\"><style>text{font-family: 'Courier New', monospace;font-size: 14px;}</style>";
    res += pcode;
    res += "Sorry, your browser does not support inline SVG.</svg>";
    return res;
  }

  toHtml(text: string, userSpec?: RenderSpec, displayWidth = -1, displayHeight = -1): string {
    const [code, label] = this.resolve(text);
    const symbol: LinearSymbol = this.encoder.encode(code);
    const internal = this.internalSpec(userSpec);

    // Same geometry as toSvg: the paths are drawn in barWidth=1 units and the human-readable
    // text sits below the bars.
    const totalWidth = this.renderer.calcTotalWidth(symbol, 1, this.barHeightValue, this.wideToNarrow);
    let totalHeight = this.barHeightValue + 4;

    let pcode = this.renderer.toSvg(symbol, internal);
    if (this.showTextFlag) {
      const textTop = this.barHeightValue + this.textGap;
      // Prefer the colour-aware variant when the renderer provides it.
      const colourAware = this.textRenderer as LinearTextRenderer & {
        paintTextSvgWithSpec?: (t: string, h: number, w: number, s: RenderSpec) => string;
      };
      if (typeof colourAware.paintTextSvgWithSpec === "function") {
        pcode += colourAware.paintTextSvgWithSpec(label, textTop, totalWidth, internal);
      } else {
        pcode += this.textRenderer.paintTextSvg(label, textTop, totalWidth);
      }
      totalHeight = this.textRenderer.calcTotalHeight(textTop, FONT_SIZE);
    }

    return htmlSnippet(totalWidth, totalHeight, displayWidth, displayHeight,
      this.specValue.displayName + " " + label, pcode);
  }

  checkSum(text: string): string {
    if (this.checkDigitSpec != null) {
      return this.checkDigitSpec.compute(text);
    }
    return this.encoder.computeCheckSum(text);
  }
}
