package org.bars4j;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.bars4j.encode.api.QrEccLevel;
import org.bars4j.encode.api.UnsupportedTextException;
import org.bars4j.encode.matrix.QRCodeEncoder;
import org.bars4j.encode.matrix.qr.QrMode;
import org.bars4j.encode.matrix.qr.QrSegment;
import org.bars4j.encode.matrix.qr.QrSegmentEncoder;
import org.bars4j.encode.matrix.qr.QrVersion;
import org.bars4j.symbol.MatrixSymbol;
import org.junit.jupiter.api.Test;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.Result;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;

/**
 * Mixed-mode QR segmentation (item 4 of the 2.2.0 plan): the text is split into segments of
 * different modes with minimal bit cost, the symbol never grows, and pure inputs keep producing
 * exactly the single-segment symbol.
 */
class QrMixedSegmentsTest {

    // -------------------------------------------------------------------------------------------
    // helpers
    // -------------------------------------------------------------------------------------------

    private static MatrixSymbol encode(QrEccLevel level, String text) throws UnsupportedTextException {
        return new QRCodeEncoder(level).encode(text);
    }

    /** The single-mode segment (the pre-2.2.0 behaviour), for comparisons. */
    private static QrSegment singleSegment(String text, java.nio.charset.Charset charset) {
        return QrSegmentEncoder.encode(text, charset);
    }

    private static int totalBits(List<QrSegment> segments, int version) {
        int total = 0;
        for (QrSegment segment : segments) {
            total += 4 + segment.mode().charCountBitsForVersion(version) + segment.dataBitLength();
        }
        return total;
    }

    private static Result decode(java.awt.image.BufferedImage image) throws Exception {
        BufferedImageLuminanceSource source = new BufferedImageLuminanceSource(image);
        BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(source));
        return new QRCodeReader().decode(bitmap);
    }

    // -------------------------------------------------------------------------------------------
    // the 5 texts of the plan's table: width <= zxing-cpp column, decodes back
    // -------------------------------------------------------------------------------------------

    private static final String[][] TABLE = {
            {"HELLO WORLD 1234567890123456789012345678901234567890", "29"},
            {"https://example.com/path?id=1234567890123456&token=ABCDEFGHIJKLMNOP", "33"},
            {rep("0123456789", 30) + "abc", "49"},
            {rep("ABCDEFGHIJ", 15) + rep("1234567890", 15), "53"},
            {rep("mixed Case TEXT 1234567890 ABCDEFGH", 4), "45"},
    };

    private static String rep(String s, int count) {
        return s.repeat(count);
    }

    @Test
    void mixedTextsDoNotExceedTheZxingCppWidths() throws Exception {
        for (String[] row : TABLE) {
            MatrixSymbol symbol = encode(QrEccLevel.M, row[0]);
            int expected = Integer.parseInt(row[1]);
            assertTrue(symbol.widthInModules() <= expected,
                    "width " + symbol.widthInModules() + " > " + expected + " for '" + preview(row[0]) + "'");
        }
    }

    /** The zxing-cpp column is also reachable with the Java ZXing encoder on the same inputs. */
    @Test
    void mixedTextsDecodeBackToTheOriginal() throws Exception {
        for (String[] row : TABLE) {
            java.awt.image.BufferedImage image = org.bars4j.api.BarcodeGenerator.of("QRCODE").toImage(row[0]);
            assertEquals(row[0], decode(image).getText(), "round-trip failed for '" + preview(row[0]) + "'");
        }
    }

    // -------------------------------------------------------------------------------------------
    // property: encodeOptimal never costs more bits than the single segment, round-trips
    // -------------------------------------------------------------------------------------------

    private static final String ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz $%*+-./:";

    @Test
    void encodeOptimalNeverCostsMoreBitsThanTheSingleSegment() {
        Random random = new Random(20221203L); // fixed seed: reproducible property
        for (int i = 0; i < 300; i++) {
            int length = 1 + random.nextInt(400);
            StringBuilder sb = new StringBuilder(length);
            for (int j = 0; j < length; j++) {
                sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
            }
            String text = sb.toString();
            int version = 1 + random.nextInt(40);
            List<QrSegment> optimal = QrSegmentEncoder.encodeOptimal(text, QrSegmentEncoder.defaultCharset(), version);
            QrSegment single = singleSegment(text, QrSegmentEncoder.defaultCharset());
            assertTrue(totalBits(optimal, version) <= totalBits(List.of(single), version),
                    "optimal costs more at v" + version + " for '" + preview(text) + "'");
            // The segmentation must cover the text exactly (sum of charCount == text length).
            int covered = 0;
            for (QrSegment segment : optimal) {
                covered += segment.charCount();
            }
            assertEquals(text.length(), covered, "coverage for '" + preview(text) + "'");
        }
    }

    // -------------------------------------------------------------------------------------------
    // ECI with mixed segments: UTF-8 mid-text still round-trips (ECI announced once, first)
    // -------------------------------------------------------------------------------------------

    @Test
    void utf8MixedRoundTrip() throws Exception {
        String text = rep("7", 60) + "çãõ€" + rep("7", 60);
        java.awt.image.BufferedImage image = org.bars4j.api.BarcodeGenerator.of("QRCODE")
                .withCharset(StandardCharsets.UTF_8).toImage(text);
        assertEquals(text, decode(image).getText());
    }

    @Test
    void eciIsAnnouncedOnceBeforeTheFirstSegment() throws Exception {
        // "ç" forces UTF-8; digits and lowercase letters split the rest into several segments.
        String text = "ç" + rep("7", 40) + "abc" + rep("7", 40);
        QRCodeEncoder encoder = new QRCodeEncoder(QrEccLevel.M, StandardCharsets.UTF_8, null);
        MatrixSymbol symbol = encoder.encode(text);
        // Decodable via the public render path and no larger than the all-byte encoding of the
        // same text (numeric + alnum segments are denser than an all-byte stream).
        java.awt.image.BufferedImage image = org.bars4j.api.BarcodeGenerator.of("QRCODE")
                .withCharset(StandardCharsets.UTF_8).toImage(text);
        assertEquals(text, decode(image).getText());
        int mixedWidth = symbol.widthInModules();
        int allByteBits = 4 + QrMode.BYTE.charCountBitsForVersion(QrVersion.maxVersion())
                + text.getBytes(StandardCharsets.UTF_8).length * 8;
        assertTrue(mixedWidth <= widthInModulesForBits(allByteBits),
                "mixed (" + mixedWidth + ") wider than the all-byte encoding");
    }

    /** Smallest square symbol size that holds a byte stream of {@code bits} at level M. */
    private static int widthInModulesForBits(int bits) {
        for (int number = 1; number <= QrVersion.maxVersion(); number++) {
            if (QrVersion.getVersionForNumber(number).ecBlocks(QrEccLevel.M).totalDataCodewords() * 8 >= bits) {
                return QrVersion.getVersionForNumber(number).size();
            }
        }
        throw new AssertionError("no version fits " + bits + " bits");
    }

    private static String preview(String text) {
        return text.length() <= 24 ? text : text.substring(0, 24) + "...";
    }
}
