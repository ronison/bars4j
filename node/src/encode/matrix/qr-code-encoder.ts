import type { MatrixEncoder } from "../api/matrix-encoder.ts";
import { UnsupportedTextException } from "../api/unsupported-text-exception.ts";
import { MatrixSymbol } from "../../symbol/matrix-symbol.ts";
import { QrBitStream } from "./qr/qr-bit-stream.ts";
import { interleave } from "./qr/qr-data-blocks.ts";
import type { QrEccLevel } from "../api/qr-ecc-level.ts";
import { QrEccLevel as EccLevel } from "../api/qr-ecc-level.ts";
import { build } from "./qr/qr-matrix-builder.ts";
import type { QrCharset } from "./qr/qr-segment-encoder.ts";
import { QrMode } from "./qr/qr-mode.ts";
import { QrSegmentEncoder, defaultCharset, eciDesignatorFor, fitsLatin1 } from "./qr/qr-segment-encoder.ts";
import { appendTo, dataBitLength } from "./qr/qr-segment.ts";
import type { QrSegment } from "./qr/qr-segment.ts";
import type { QrVersion } from "./qr/qr-version.ts";
import { getVersionForNumber, maxVersion, totalDataCodewords } from "./qr/qr-version.ts";
import { charCountBitsForVersion } from "./qr/qr-mode.ts";

/**
 * Self-contained QRCode encoder (versions 1-40, ECC levels L/M/Q/H, numeric/alphanumeric/byte
 * modes, with ECI announcement for non-default character sets). No runtime dependency on any
 * external QR library.
 *
 * <p>Character set handling: the historical default is ISO-8859-1. The {@code AUTO_CHARSET}
 * sentinel lets the encoder pick per text: ISO-8859-1 when the text fits it, UTF-8 (announced
 * with an ECI) when it does not, so no character is silently lost.
 *
 * Port of {@code org.bars4j.encode.matrix.QRCodeEncoder}.
 */
export class QRCodeEncoder implements MatrixEncoder {
  private static readonly QUIET_ZONE = 4;

  /** Charset sentinel: pick ISO-8859-1 per text, falling back to UTF-8 with an ECI. */
  static readonly AUTO_CHARSET = "AUTO";

  private readonly level: QrEccLevel;
  private readonly textCharset: QrCharset;
  private readonly forcedVersion: number | null;

  constructor(eccLevel: QrEccLevel = EccLevel.M, charset: QrCharset = defaultCharset(), forcedVersion: number | null = null) {
    this.level = eccLevel;
    this.textCharset = charset;
    this.forcedVersion = forcedVersion;
  }

  /** Returns a copy of this encoder with the given character set. */
  withCharset(charset: QrCharset): QRCodeEncoder {
    return new QRCodeEncoder(this.level, charset, this.forcedVersion);
  }

  /** Returns a copy of this encoder with the given error correction level. */
  withEcc(eccLevel: QrEccLevel): QRCodeEncoder {
    return new QRCodeEncoder(eccLevel, this.textCharset, this.forcedVersion);
  }

  eccLevel(): QrEccLevel {
    return this.level;
  }

  encode(text: string): MatrixSymbol {
    if (text == null) {
      throw new UnsupportedTextException("Text must not be null");
    }
    if (text.length === 0) {
      throw new UnsupportedTextException("Text must not be empty");
    }
    const charset = this.effectiveCharset(text);
    // Optimal mixed-mode segmentation, computed per candidate version (the segment headers
    // depend on the version group).
    const { segments, version: versionNumber } = this.segmentsFor(text, charset);
    // An ECI only qualifies byte-mode data (numeric/alphanumeric/Kanji have a fixed meaning);
    // announcing UTF-8 before a Kanji segment makes ECI-aware decoders misread it.
    const eci = segments.some((s) => s.mode === QrMode.BYTE) ? this.eciDesignator(charset) : null;
    const version = getVersionForNumber(versionNumber);
    const ecBlocks = version.ecBlocks(this.level);

    const stream = new QrBitStream();
    if (eci !== null) {
      // ECI segment: mode 0111, 8-bit assignment number (ISO/IEC 18004 §7.4.2.2), announced
      // once before the first data segment.
      stream.append(0b0111, 4);
      stream.append(eci, 8);
    }
    for (const segment of segments) {
      appendTo(segment, stream, version.versionNumber());
    }
    stream.padToCapacity(totalDataCodewords(ecBlocks));

    const dataCodewords = stream.toCodewords();
    const codewords = interleave(dataCodewords, ecBlocks);
    const modules = build(version, this.level, codewords);
    return new MatrixSymbol(modules, QRCodeEncoder.QUIET_ZONE);
  }

  /** The character set used for the given text (resolves the auto sentinel per text). */
  private effectiveCharset(text: string): QrCharset {
    if (this.textCharset === QRCodeEncoder.AUTO_CHARSET) {
      return fitsLatin1(text) ? defaultCharset() : "UTF-8";
    }
    if (this.textCharset === "ISO-8859-1" && !fitsLatin1(text)) {
      // An explicit ISO-8859-1 must not silently substitute '?': reject instead.
      throw new UnsupportedTextException(
        "Text cannot be encoded in ISO-8859-1; choose a charset that covers it",
      );
    }
    return this.textCharset;
  }

  /** The ECI designator announced before the data segments, or {@code null} for none. */
  private eciDesignator(charset: QrCharset): number | null {
    const designator = eciDesignatorFor(charset);
    if (designator !== null && designator > 127) {
      // Designations above 127 need a 2- or 3-byte encoding (ISO/IEC 18004 §7.4.2.2);
      // the single-byte header below only supports 0-127.
      throw new Error("ECI designator too large for a single-byte header: " + designator);
    }
    return designator;
  }

  computeCheckSum(_text: string): string {
    // QRCode error correction is computed internally, there is no external check digit.
    return "";
  }

  /** The segments and version for the given text: the per-version DP result at the smallest fitting version. */
  private segmentsFor(text: string, charset: QrCharset): { segments: QrSegment[]; version: number } {
    if (this.forcedVersion !== null) {
      const segments = QrSegmentEncoder.encodeOptimal(text, charset, this.forcedVersion);
      if (this.requiredBits(segments, this.forcedVersion) > this.capacityOf(this.forcedVersion)) {
        throw new UnsupportedTextException(
          "Data does not fit in forced version " + this.forcedVersion + " at level " + this.level,
        );
      }
      return { segments, version: this.forcedVersion };
    }
    // The DP is cheap (O(n) per version); run it per candidate until the stream fits: pick the
    // smallest version whose optimal stream fits.
    for (let number = 1; number <= maxVersion(); number++) {
      const segments = QrSegmentEncoder.encodeOptimal(text, charset, number);
      if (this.requiredBits(segments, number) <= this.capacityOf(number)) {
        return { segments, version: number };
      }
    }
    throw new UnsupportedTextException("Data too large for QRCode versions 1-" + maxVersion());
  }

  private capacityOf(number: number): number {
    return totalDataCodewords(getVersionForNumber(number).ecBlocks(this.level)) * 8;
  }

  private requiredBits(segments: QrSegment[], version: number): number {
    let total = 0;
    for (const segment of segments) {
      total += 4 + charCountBitsForVersion(segment.mode, version) + dataBitLength(segment);
    }
    return total;
  }
}
