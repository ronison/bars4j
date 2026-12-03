/**
 * Rendering options.
 *
 * Port of {@code org.bars4j.render.RenderSpec}.
 *
 * <p>The geometry fields ({@code barWidth}, {@code barHeight}, {@code wideRatio}) accept the
 * {@code 0} sentinel meaning "use the format's registered geometry"; the upper bounds match the
 * Java validation so an untrusted request cannot request a bitmap large enough to exhaust the
 * heap (resource-exhaustion DoS).
 */
export interface RenderSpec {
  /** Width of one narrow module for linear symbols, in pixels (0 = format default). */
  readonly barWidth: number;
  /** Bar height for linear symbols, in pixels (0 = format default). */
  readonly barHeight: number;
  /** Wide-to-narrow ratio for wide-ratio coded linear symbols (0 = format default). */
  readonly wideRatio: number;
  /** Size of one module for matrix symbols, in pixels (0 = format default). */
  readonly moduleSize: number;
  /** Bar/module colour. */
  readonly foreground: string;
  /** Background colour. */
  readonly background: string;
}

/** Upper bounds for the module/bar dimensions, so an untrusted request cannot request a
 * bitmap large enough to exhaust the heap (resource-exhaustion DoS). */
export const MAX_BAR_WIDTH = 100;
export const MAX_BAR_HEIGHT = 10_000;
export const MAX_MODULE_SIZE = 100;

export function renderSpec(
  barWidth: number,
  barHeight: number,
  wideRatio: number,
  moduleSize: number,
  foreground: string,
  background: string,
): RenderSpec {
  if (!Number.isInteger(barWidth) || barWidth < 0 || barWidth > MAX_BAR_WIDTH) {
    throw new Error(`barWidth must be 0 (format default) or an integer between 1 and ${MAX_BAR_WIDTH}`);
  }
  if (!Number.isInteger(barHeight) || barHeight < 0 || barHeight > MAX_BAR_HEIGHT) {
    throw new Error(`barHeight must be 0 (format default) or an integer between 1 and ${MAX_BAR_HEIGHT}`);
  }
  if (!Number.isInteger(moduleSize) || moduleSize < 0 || moduleSize > MAX_MODULE_SIZE) {
    throw new Error(`moduleSize must be 0 (format default) or an integer between 1 and ${MAX_MODULE_SIZE}`);
  }
  if (wideRatio < 0 || (wideRatio > 0 && wideRatio < 1.0)) {
    throw new Error("wideRatio must be 0 (format default) or >= 1.0");
  }
  return { barWidth, barHeight, wideRatio, moduleSize, foreground, background };
}

/** True when the spec uses the 0 sentinel for the linear narrow-module width. */
export function isDefaultBarWidth(spec: RenderSpec): boolean {
  return spec.barWidth === 0;
}

/** True when the spec uses the 0 sentinel for the linear bar height. */
export function isDefaultBarHeight(spec: RenderSpec): boolean {
  return spec.barHeight === 0;
}

/** True when the spec uses the 0 sentinel for the wide-to-narrow ratio. */
export function isDefaultWideRatio(spec: RenderSpec): boolean {
  return spec.wideRatio === 0;
}

/** True when the spec uses the 0 sentinel for the matrix module size. */
export function isDefaultModuleSize(spec: RenderSpec): boolean {
  return spec.moduleSize === 0;
}

/** Linear preset: geometry 0 (the "use the format's registered geometry" sentinel). */
export function linearDefaults(): RenderSpec {
  return renderSpec(0, 0, 0, 0, "#000000", "#ffffff");
}

/** Matrix preset: geometry 0 (the "use the format's registered geometry" sentinel). */
export function matrixDefaults(): RenderSpec {
  return renderSpec(0, 0, 0, 0, "#000000", "#ffffff");
}

/** A stepwise builder for {@link RenderSpec}. Unset fields keep the builder defaults:
 *  geometry 0 ("use the format's registered geometry") and black on white. {@link build}
 *  calls the validating factory, so every bound validation applies.
 *
 *  Port of the {@code RenderSpec.Builder} nested class. */
export class RenderSpecBuilder {
  private barWidthValue = 0;
  private barHeightValue = 0;
  private wideRatioValue = 0;
  private moduleSizeValue = 0;
  private foregroundValue = "#000000";
  private backgroundValue = "#ffffff";

  /** Width of one narrow module for linear symbols, in pixels (0 = format default). */
  barWidth(barWidth: number): this {
    this.barWidthValue = barWidth;
    return this;
  }

  /** Bar height for linear symbols, in pixels (0 = format default). */
  barHeight(barHeight: number): this {
    this.barHeightValue = barHeight;
    return this;
  }

  /** Wide-to-narrow ratio for wide-ratio coded linear symbols (0 = format default). */
  wideRatio(wideRatio: number): this {
    this.wideRatioValue = wideRatio;
    return this;
  }

  /** Size of one module for matrix symbols, in pixels (0 = format default). */
  moduleSize(moduleSize: number): this {
    this.moduleSizeValue = moduleSize;
    return this;
  }

  /** Bar/module colour. */
  foreground(foreground: string): this {
    this.foregroundValue = foreground;
    return this;
  }

  /** Background colour. */
  background(background: string): this {
    this.backgroundValue = background;
    return this;
  }

  /** Builds the spec through the validating factory (all bound validations apply). */
  build(): RenderSpec {
    return renderSpec(this.barWidthValue, this.barHeightValue, this.wideRatioValue,
      this.moduleSizeValue, this.foregroundValue, this.backgroundValue);
  }
}

/** A builder pre-filled with the given spec's values. */
export function toBuilder(spec: RenderSpec): RenderSpecBuilder {
  return new RenderSpecBuilder()
    .barWidth(spec.barWidth)
    .barHeight(spec.barHeight)
    .wideRatio(spec.wideRatio)
    .moduleSize(spec.moduleSize)
    .foreground(spec.foreground)
    .background(spec.background);
}
