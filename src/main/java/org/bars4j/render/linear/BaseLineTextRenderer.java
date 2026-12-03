package org.bars4j.render.linear;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.image.BufferedImage;

import org.bars4j.render.RenderSpec;
import org.bars4j.util.Escapes;

/**
 * Draws a single centred line of text under the barcode (default for most linear formats).
 */
public final class BaseLineTextRenderer implements LinearTextRenderer {

    /** Explicit public constructor: the registry and custom formats instantiate this class. */
    public BaseLineTextRenderer() {
    }

    private static final int FONT_SIZE = 14;

    @Override
    public void paintText(BufferedImage barcode, String text, int nWidth) {
        paintText(barcode, text, nWidth, null);
    }

    @Override
    public void paintText(BufferedImage barcode, String text, int nWidth, RenderSpec spec) {
        Color background = spec != null && spec.background() != null ? spec.background() : Color.WHITE;
        Color foreground = spec != null && spec.foreground() != null ? spec.foreground() : Color.BLACK;
        // The label font honours the spec's fontSize (14 when unspecified), so the raster label
        // matches the SVG label for any font size.
        int fontSize = spec != null && spec.fontSize() > 0 ? spec.fontSize() : FONT_SIZE;
        Graphics g2d = barcode.getGraphics();
        Font f = new Font("monospace", Font.PLAIN, fontSize);
        g2d.setFont(f);
        // Anti-aliased glyphs: without this hint the label rasterises jagged in the exported PNG.
        // Bars are axis-aligned fills, so the hint does not affect them.
        if (g2d instanceof java.awt.Graphics2D g2) {
            g2.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING,
                    java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        }
        FontMetrics fm = g2d.getFontMetrics();
        int h = fm.getHeight();
        int center = (barcode.getWidth() - fm.stringWidth(text)) / 2;

        g2d.setColor(background);
        // clear a line at the top
        g2d.fillRect(0, 0, barcode.getWidth(), barcode.getHeight() * 1 / 20);
        // clear a line at the bottom
        g2d.fillRect(0, barcode.getHeight() - (h * 9 / 10), barcode.getWidth(), (h * 9 / 10));

        g2d.setColor(foreground);
        g2d.drawString(text, center, barcode.getHeight() - (h / 10));
        g2d.dispose();
    }

    /**
     * The centred label does not align with individual modules, so the fractional module width
     * (the horizontal scale factor) is ignored — the font size stays fixed. Honouring it would
     * scale the font (and the cleared band) with the x-dimension and wipe, for instance, the
     * ITF-14 bottom bearer bar.
     */
    @Override
    public void paintText(BufferedImage barcode, String text, double nWidth, RenderSpec spec) {
        paintText(barcode, text, 1, spec);
    }

    @Override
    public String paintTextSvg(String text, int barHeight, int nWidth) {
        return paintTextSvg(text, barHeight, nWidth, null);
    }

    @Override
    public String paintTextSvg(String text, int barHeight, int nWidth, RenderSpec spec) {
        StringBuilder res = new StringBuilder();
        // TEXT AREA
        res.append("<path fill=\"");
        res.append(ColorUtil.hex(spec != null && spec.background() != null ? spec.background() : Color.WHITE));
        res.append("\" d=\"M0 ");
        res.append(barHeight);
        res.append("h");
        res.append(nWidth);
        res.append("v");
        res.append(FONT_SIZE);
        res.append("H0z\"/>");
        // TEXT
        res.append("<text x=\"");
        res.append(nWidth / 2);
        res.append("\" y=\"");
        res.append(barHeight + FONT_SIZE - 2);
        res.append("\" class=\"small\" text-anchor=\"middle\">");
        res.append(Escapes.text(text));
        res.append("</text>");
        return res.toString();
    }

    @Override
    public int calcTotalHeight(int barHeight, int fontSize) {
        return barHeight + fontSize;
    }
}
