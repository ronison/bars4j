package org.bars4j.render;

import java.awt.Color;

/**
 * Rendering options.
 *
 * @param barWidth     width of one narrow module for linear symbols, in pixels
 * @param barHeight    bar height for linear symbols, in pixels
 * @param wideRatio    wide-to-narrow ratio for wide-ratio coded linear symbols
 * @param moduleSize   size of one module for matrix symbols, in pixels
 * @param foreground   bar/module colour
 * @param background   background colour
 * @param quietZone    quiet zone width around the symbol, in modules per side for both linear
 *                     and matrix symbols (linear renderers scale it by the narrow-module
 *                     {@code barWidth}, matrix renderers by {@code moduleSize}; 0 draws no
 *                     quiet zone)
 * @param fontSize     font size of the human-readable label for linear symbols, in pixels
 */
public record RenderSpec(int barWidth, int barHeight, double wideRatio, int moduleSize,
                         Color foreground, Color background, int quietZone, int fontSize) {

    /** Upper bound for the module/bar dimensions, so an untrusted request cannot request a
     * bitmap large enough to exhaust the heap (resource-exhaustion DoS). */
    public static final int MAX_BAR_WIDTH = 100;
    public static final int MAX_BAR_HEIGHT = 10_000;
    public static final int MAX_MODULE_SIZE = 100;
    /** Upper bound for the quiet zone (in modules for matrix symbols). */
    public static final int MAX_QUIET_ZONE = 100;
    /** Upper bound for the human-readable label font size. */
    public static final int MAX_FONT_SIZE = 200;

    /** Default quiet zone width (in modules for matrix symbols). */
    public static final int DEFAULT_QUIET_ZONE = 10;
    /** Default font size of the human-readable label. */
    public static final int DEFAULT_FONT_SIZE = 14;

    public RenderSpec {
        // A geometry field of 0 is a sentinel meaning "use the format's registered geometry"
        // (x-dimension, bar height, wide ratio); the upper bounds stay, so an untrusted request
        // still cannot request a bitmap large enough to exhaust the heap.
        if (barWidth < 0 || barWidth > MAX_BAR_WIDTH) {
            throw new IllegalArgumentException("barWidth must be 0 (format default) or between 1 and " + MAX_BAR_WIDTH);
        }
        if (barHeight < 0 || barHeight > MAX_BAR_HEIGHT) {
            throw new IllegalArgumentException("barHeight must be 0 (format default) or between 1 and " + MAX_BAR_HEIGHT);
        }
        if (moduleSize < 0 || moduleSize > MAX_MODULE_SIZE) {
            throw new IllegalArgumentException("moduleSize must be 0 (format default) or between 1 and " + MAX_MODULE_SIZE);
        }
        if (wideRatio != 0 && wideRatio < 1.0) {
            throw new IllegalArgumentException("wideRatio must be 0 (format default) or >= 1.0");
        }
        if (quietZone < 0 || quietZone > MAX_QUIET_ZONE) {
            throw new IllegalArgumentException("quietZone must be between 0 and " + MAX_QUIET_ZONE);
        }
        if (fontSize <= 0 || fontSize > MAX_FONT_SIZE) {
            throw new IllegalArgumentException("fontSize must be between 1 and " + MAX_FONT_SIZE);
        }
    }

    /** True when the field is the "use the format's geometry" sentinel. */
    public boolean isDefaultBarWidth() {
        return barWidth == 0;
    }

    /** True when the field is the "use the format's geometry" sentinel. */
    public boolean isDefaultBarHeight() {
        return barHeight == 0;
    }

    /** True when the field is the "use the format's geometry" sentinel. */
    public boolean isDefaultWideRatio() {
        return wideRatio == 0;
    }

    /** Four-argument constructor keeping the historical defaults (quiet zone 10, font size 14). */
    public RenderSpec(int barWidth, int barHeight, double wideRatio, int moduleSize,
                      Color foreground, Color background) {
        this(barWidth, barHeight, wideRatio, moduleSize, foreground, background,
                DEFAULT_QUIET_ZONE, DEFAULT_FONT_SIZE);
    }

    public static RenderSpec linearDefaults() {
        // Geometry 0: use the format's registered geometry (the 1.3.0 behaviour).
        return new RenderSpec(0, 0, 0.0, 0, Color.BLACK, Color.WHITE,
                DEFAULT_QUIET_ZONE, DEFAULT_FONT_SIZE);
    }

    public static RenderSpec matrixDefaults() {
        // Geometry 0: use the format's registered module size (the 1.3.0 behaviour).
        return new RenderSpec(0, 0, 0.0, 0, Color.BLACK, Color.WHITE,
                DEFAULT_QUIET_ZONE, DEFAULT_FONT_SIZE);
    }

    /** A stepwise builder for {@link RenderSpec}. Unset fields keep the builder defaults:
     *  geometry 0 ("use the format's registered geometry"), black on white, quiet zone 10 and
     *  a 14px label. {@link #build} calls the canonical constructor, so every bound validation
     *  applies. */
    public static Builder builder() {
        return new Builder();
    }

    /** A builder pre-filled with this spec's values. */
    public Builder toBuilder() {
        Builder builder = new Builder();
        builder.barWidth = barWidth;
        builder.barHeight = barHeight;
        builder.wideRatio = wideRatio;
        builder.moduleSize = moduleSize;
        builder.foreground = foreground;
        builder.background = background;
        builder.quietZone = quietZone;
        builder.fontSize = fontSize;
        return builder;
    }

    public static final class Builder {

        private int barWidth = 0;
        private int barHeight = 0;
        private double wideRatio = 0.0;
        private int moduleSize = 0;
        private Color foreground = Color.BLACK;
        private Color background = Color.WHITE;
        private int quietZone = DEFAULT_QUIET_ZONE;
        private int fontSize = DEFAULT_FONT_SIZE;

        private Builder() {
        }

        /** Width of one narrow module for linear symbols, in pixels (0 = format default). */
        public Builder barWidth(int barWidth) {
            this.barWidth = barWidth;
            return this;
        }

        /** Bar height for linear symbols, in pixels (0 = format default). */
        public Builder barHeight(int barHeight) {
            this.barHeight = barHeight;
            return this;
        }

        /** Wide-to-narrow ratio for wide-ratio coded linear symbols (0 = format default). */
        public Builder wideRatio(double wideRatio) {
            this.wideRatio = wideRatio;
            return this;
        }

        /** Size of one module for matrix symbols, in pixels (0 = format default). */
        public Builder moduleSize(int moduleSize) {
            this.moduleSize = moduleSize;
            return this;
        }

        /** Bar/module colour ({@code null} falls back to black). */
        public Builder foreground(Color foreground) {
            this.foreground = foreground;
            return this;
        }

        /** Background colour ({@code null} falls back to white). */
        public Builder background(Color background) {
            this.background = background;
            return this;
        }

        /** Quiet zone width around the symbol, in modules per side. */
        public Builder quietZone(int quietZone) {
            this.quietZone = quietZone;
            return this;
        }

        /** Font size of the human-readable label for linear symbols, in pixels. */
        public Builder fontSize(int fontSize) {
            this.fontSize = fontSize;
            return this;
        }

        /** Builds the spec through the canonical constructor (all bound validations apply). */
        public RenderSpec build() {
            return new RenderSpec(barWidth, barHeight, wideRatio, moduleSize,
                    foreground, background, quietZone, fontSize);
        }
    }
}
