package org.bars4j.encode.matrix;

import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.bars4j.encode.api.MatrixEncoder;
import org.bars4j.encode.api.QrEccLevel;
import org.bars4j.encode.api.UnsupportedTextException;
import org.bars4j.encode.matrix.qr.QrBitStream;
import org.bars4j.encode.matrix.qr.QrDataBlocks;
import org.bars4j.encode.matrix.qr.QrMatrixBuilder;
import org.bars4j.encode.matrix.qr.QrMode;
import org.bars4j.encode.matrix.qr.QrSegment;
import org.bars4j.encode.matrix.qr.QrSegmentEncoder;
import org.bars4j.encode.matrix.qr.QrVersion;
import org.bars4j.symbol.MatrixSymbol;

/**
 * Self-contained QRCode encoder (versions 1-40, ECC levels L/M/Q/H, numeric/alphanumeric/byte
 * modes, with ECI announcement for non-default character sets). No runtime dependency on any
 * external QR library.
 *
 * <p>Character set handling: the historical default is ISO-8859-1. {@link #AUTO_CHARSET} lets the
 * encoder pick per text: ISO-8859-1 when the text fits it, UTF-8 (announced with an ECI) when it
 * does not, so no character is silently lost. An explicit ISO-8859-1 rejects non-encodable text
 * with a checked {@link UnsupportedTextException} instead of substituting {@code ?}.
 */
public final class QRCodeEncoder implements MatrixEncoder {

    private static final int QUIET_ZONE = 4;

    /** Charset sentinel: pick ISO-8859-1 per text, falling back to UTF-8 with an ECI. */
    public static final Charset AUTO_CHARSET = new Charset("Bars4J-Auto", null) {
        @Override
        public boolean contains(Charset cs) {
            return false;
        }

        @Override
        public CharsetDecoder newDecoder() {
            throw new UnsupportedOperationException("AUTO_CHARSET is an encoder-side sentinel only");
        }

        @Override
        public CharsetEncoder newEncoder() {
            throw new UnsupportedOperationException("AUTO_CHARSET is an encoder-side sentinel only");
        }
    };

    private final QrEccLevel eccLevel;
    private final Charset charset;
    private final Integer forcedVersion;

    public QRCodeEncoder() {
        this(QrEccLevel.M, QrSegmentEncoder.defaultCharset(), null);
    }

    public QRCodeEncoder(QrEccLevel eccLevel) {
        this(eccLevel, QrSegmentEncoder.defaultCharset(), null);
    }

    public QRCodeEncoder(QrEccLevel eccLevel, Charset charset, Integer forcedVersion) {
        this.eccLevel = eccLevel;
        this.charset = charset;
        this.forcedVersion = forcedVersion;
    }

    /** Returns a copy of this encoder with the given character set. */
    public QRCodeEncoder withCharset(Charset charset) {
        return new QRCodeEncoder(eccLevel, charset, forcedVersion);
    }

    /** Returns a copy of this encoder with the given error correction level. */
    public QRCodeEncoder withEcc(QrEccLevel eccLevel) {
        return new QRCodeEncoder(eccLevel, charset, forcedVersion);
    }

    public QrEccLevel eccLevel() {
        return eccLevel;
    }

    @Override
    public MatrixSymbol encode(String text) throws UnsupportedTextException {
        if (text == null) {
            throw new UnsupportedTextException("Text must not be null");
        }
        if (text.isEmpty()) {
            throw new UnsupportedTextException("Text must not be empty");
        }
        Charset effective = effectiveCharset(text);
        // Mixed-mode segmentation (2.2.0): the optimal split depends on the version group
        // (the character-count headers), so each candidate version gets its own segmentation.
        // An ECI only qualifies byte-mode data: numeric, alphanumeric and Kanji segments have a
        // fixed interpretation, and announcing e.g. UTF-8 before a Kanji segment makes decoders
        // that honour the ECI (zxing-cpp, many phone scanners) misread the Shift-JIS values.
        // With mixed segments the ECI decision is "some segment is BYTE", announced once,
        // before the first segment.
        QrVersion version = chooseVersion(text, effective);
        List<QrSegment> segments = QrSegmentEncoder.encodeOptimal(text, effective, version.versionNumber());
        boolean hasByte = false;
        for (QrSegment segment : segments) {
            hasByte |= segment.mode() == QrMode.BYTE;
        }
        Integer eci = hasByte ? eciDesignator(effective) : null;
        QrVersion.EcBlocks ecBlocks = version.ecBlocks(eccLevel);

        QrBitStream stream = new QrBitStream();
        if (eci != null) {
            // ECI segment: mode 0111, 8-bit assignment number (ISO/IEC 18004 §7.4.2.2).
            stream.append(0b0111, 4);
            stream.append(eci, 8);
        }
        for (QrSegment segment : segments) {
            segment.appendTo(stream, version.versionNumber());
        }
        stream.padToCapacity(ecBlocks.totalDataCodewords());

        int[] dataCodewords = stream.toCodewords();
        int[] codewords = QrDataBlocks.interleave(dataCodewords, ecBlocks);
        boolean[][] modules = QrMatrixBuilder.build(version, eccLevel, codewords);
        return new MatrixSymbol(modules, QUIET_ZONE);
    }

    /** The character set used for the given text (resolves the auto sentinel per text). */
    private Charset effectiveCharset(String text) throws UnsupportedTextException {
        if (AUTO_CHARSET.equals(charset)) {
            return fitsLatin1(text) ? QrSegmentEncoder.defaultCharset() : StandardCharsets.UTF_8;
        }
        if (StandardCharsets.ISO_8859_1.equals(charset) && !fitsLatin1(text)) {
            // An explicit ISO-8859-1 must not silently substitute '?': reject instead.
            throw new UnsupportedTextException(
                    "Text cannot be encoded in ISO-8859-1; choose a charset that covers it");
        }
        return charset;
    }

    /** True when every character of the text is encodable in ISO-8859-1. */
    private static boolean fitsLatin1(String text) {
        CharsetEncoder encoder = StandardCharsets.ISO_8859_1.newEncoder()
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .onMalformedInput(CodingErrorAction.REPORT);
        return encoder.canEncode(text);
    }

    /** The ECI designator announced before the data segments, or {@code null} for none. */
    private Integer eciDesignator(Charset effective) {
        Integer designator = QrSegmentEncoder.eciDesignatorFor(effective);
        if (designator != null && designator > 127) {
            // Designations above 127 need a 2- or 3-byte encoding (ISO/IEC 18004 §7.4.2.2);
            // the single-byte header below only supports 0-127.
            throw new IllegalArgumentException("ECI designator too large for a single-byte header: " + designator);
        }
        return designator;
    }

    @Override
    public String computeCheckSum(String text) {
        // QRCode error correction is computed internally, there is no external check digit.
        return "";
    }

    private QrVersion chooseVersion(String text, Charset effective) throws UnsupportedTextException {
        if (forcedVersion != null) {
            QrVersion version = QrVersion.getVersionForNumber(forcedVersion);
            List<QrSegment> segments = QrSegmentEncoder.encodeOptimal(text, effective, forcedVersion);
            if (requiredBits(segments, forcedVersion) + eciBits(segments, effective)
                    > version.ecBlocks(eccLevel).totalDataCodewords() * 8) {
                throw new UnsupportedTextException(
                        "Data does not fit in forced version " + forcedVersion + " at level " + eccLevel);
            }
            return version;
        }
        for (int number = 1; number <= QrVersion.maxVersion(); number++) {
            QrVersion version = QrVersion.getVersionForNumber(number);
            List<QrSegment> segments = QrSegmentEncoder.encodeOptimal(text, effective, number);
            if (requiredBits(segments, number) + eciBits(segments, effective)
                    <= version.ecBlocks(eccLevel).totalDataCodewords() * 8) {
                return version;
            }
        }
        throw new UnsupportedTextException("Data too large for QRCode versions 1-" + QrVersion.maxVersion());
    }

    /** The 12 ECI header bits when the charset needs an announcement and the split has BYTE data. */
    private static int eciBits(List<QrSegment> segments, Charset effective) {
        if (QrSegmentEncoder.eciDesignatorFor(effective) == null) {
            return 0;
        }
        for (QrSegment segment : segments) {
            if (segment.mode() == QrMode.BYTE) {
                return 12;
            }
        }
        return 0;
    }

    private static int requiredBits(List<QrSegment> segments, int version) {
        int total = 0;
        for (QrSegment segment : segments) {
            total += 4 + segment.mode().charCountBitsForVersion(version) + segment.dataBitLength();
        }
        return total;
    }
}
