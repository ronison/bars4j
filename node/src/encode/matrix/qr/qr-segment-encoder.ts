import { qrSegment } from "./qr-segment.ts";
import type { QrSegment } from "./qr-segment.ts";
import { QrMode, charCountBitsForVersion } from "./qr-mode.ts";

/**
 * Turns input text into a {@link QrSegment}, choosing the densest single data mode able to
 * represent the whole string.
 *
 * Port of {@code org.bars4j.encode.matrix.qr.QrSegmentEncoder}.
 */

/** The byte-mode charsets supported by the encoder ("AUTO" is the pick-per-text sentinel). */
export type QrCharset = "ISO-8859-1" | "UTF-8" | "AUTO";

/** Characters of alphanumeric mode, listed in their 6-bit code order (ISO/IEC 18004). */
export const ALPHANUMERIC_CHARSET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:";

/** Lower and upper Shift-JIS code ranges that Kanji mode can represent. */
const KANJI_SJIS_FIRST = 0x8140;
const KANJI_SJIS_FIRST_LAST = 0x9ffc;
const KANJI_SJIS_SECOND = 0xe040;
const KANJI_SJIS_SECOND_LAST = 0xebbf;

/** Reverse lookup for {@link ALPHANUMERIC_CHARSET}; negative where the character is absent. */
const ALPHANUMERIC_CODE = new Int32Array(128).fill(-1);
for (let i = 0; i < ALPHANUMERIC_CHARSET.length; i++) {
  ALPHANUMERIC_CODE[ALPHANUMERIC_CHARSET.charCodeAt(i)] = i;
}

/**
 * Reverse Shift-JIS lookup for Kanji mode, built once by decoding every valid two-byte pair.
 * Node exposes no built-in Shift-JIS <em>encoder</em>, but the full-ICU {@code TextDecoder} can
 * decode it, so we invert that mapping. Characters that Node maps to more than one Shift-JIS pair
 * keep the first pair seen, which may differ from the JDK's canonical choice in rare cases.
 */
const SHIFT_JIS_REVERSE = new Map<number, number>();

function buildShiftJisReverse(): void {
  const decoder = new TextDecoder("shift_jis", { fatal: true });
  const leads: number[] = [];
  for (let b = 0x81; b <= 0x9f; b++) {
    leads.push(b);
  }
  for (let b = 0xe0; b <= 0xef; b++) {
    leads.push(b);
  }
  for (const lead of leads) {
    for (let trail = 0x40; trail <= 0xfc; trail++) {
      if (trail === 0x7f) {
        continue;
      }
      let decoded: string;
      try {
        decoded = decoder.decode(new Uint8Array([lead, trail]));
      } catch {
        continue;
      }
      if (decoded.length === 1) {
        const codePoint = decoded.charCodeAt(0);
        if (!SHIFT_JIS_REVERSE.has(codePoint)) {
          SHIFT_JIS_REVERSE.set(codePoint, (lead << 8) | trail);
        }
      }
    }
  }
}

buildShiftJisReverse();

/** Charset used by byte mode when the caller does not choose one. */
export function defaultCharset(): QrCharset {
  return "ISO-8859-1";
}

/** Encodes text in the requested charset, mirroring {@code String.getBytes(charset)}. */
export function encodeText(text: string, charset: QrCharset): Uint8Array {
  if (charset === "UTF-8") {
    return new Uint8Array(Buffer.from(text, "utf8"));
  }
  const bytes = new Uint8Array(text.length);
  for (let i = 0; i < text.length; i++) {
    const code = text.charCodeAt(i);
    bytes[i] = code <= 0xff ? code : 0x3f;
  }
  return bytes;
}

/** True when every character of the text is encodable in ISO-8859-1. */
export function fitsLatin1(text: string): boolean {
  for (let i = 0; i < text.length; i++) {
    if (text.charCodeAt(i) > 0xff) {
      return false;
    }
  }
  return true;
}

/** ECI designator announced before the byte segments, or {@code null} for none. */
export function eciDesignatorFor(charset: QrCharset): number | null {
  if (charset === "UTF-8") {
    return 26; // ECI 26: UTF-8
  }
  if (charset === "ISO-8859-1") {
    return null; // the historical default, announced implicitly
  }
  return null; // the AUTO sentinel resolves per text before reaching byte mode
}

export class QrSegmentEncoder {
  private constructor() {}

  static encode(text: string, charset: QrCharset): QrSegment {
    if (isAllDigits(text)) {
      return numericSegment(text);
    }
    if (isAllKanji(text)) {
      return kanjiSegment(text);
    }
    if (isAllAlphanumeric(text)) {
      return alphanumericSegment(text);
    }
    return byteSegment(text, charset);
  }

  /**
   * Splits the text into segments of different modes with minimal total bit cost, computed per
   * version (the segment headers depend on the version group). Pure inputs (only digits, only
   * alphanumeric, only Kanji) naturally come out as the same single segment the densest-mode
   * selection produces. Kanji never mixes: if the whole text is Kanji the single Kanji segment
   * is returned, otherwise the DP only considers NUMERIC, ALPHANUMERIC and BYTE.
   *
   * Port of {@code org.bars4j.encode.matrix.qr.QrSegmentEncoder.encodeOptimal}.
   *
   * @param version the QR symbol version (1-40) whose header widths apply
   */
  static encodeOptimal(text: string, charset: QrCharset, version: number): QrSegment[] {
    if (isAllKanji(text)) {
      // Kanji never mixes: keep the historical single-segment path bit for bit.
      return [kanjiSegment(text)];
    }
    const n = text.length;
    // DP state per mode: minimal bit cost (in sixths of a bit) and, on equal cost, the
    // smallest segment count — compared lexicographically. The secondary criterion keeps an
    // equal-cost all-byte encoding ahead of a split, so tie cases like "Bars4J-128" keep
    // producing exactly the single-segment symbol (and match the ZXing reference).
    const cost = new Array<number>(3);
    const count = new Array<number>(3);
    const nextCost = new Array<number>(3);
    const nextCount = new Array<number>(3);
    // back pointers: for each position and mode, the mode of the previous segment start
    const from = Array.from({ length: 3 }, () => new Array<number>(n + 1).fill(0));
    // Every segment, including the first, pays its header (4 mode bits + character count)
    // when it opens: the states start at position 0 with a freshly opened (still empty)
    // segment of each mode. A "switch" out of an empty segment costs two headers and can
    // never win, so no empty segment materializes.
    for (let m = 0; m < 3; m++) {
      cost[m] = (4 + charCountBitsForVersion(modeAt(m), version)) * SIX;
      count[m] = 1;
    }

    // Pre-compute the byte lengths (a character may encode to 1-4 bytes; unpaired surrogates to
    // one '?' byte like byteSegment does). A surrogate pair is ONE character — 4 bytes in UTF-8,
    // two '?' bytes elsewhere — and never splits: the switch transition below is disabled
    // between its halves so the cost model stays exact.
    const byteLen = new Array<number>(n);
    for (let i = 0; i < n; i++) {
      const c = text.charCodeAt(i);
      const isHigh = c >= 0xd800 && c <= 0xdbff;
      const isLowNext = i + 1 < n && text.charCodeAt(i + 1) >= 0xdc00 && text.charCodeAt(i + 1) <= 0xdfff;
      if (isHigh && isLowNext) {
        if (charset === "UTF-8") {
          byteLen[i] = 4; // the pair encodes as one 4-byte character
          byteLen[i + 1] = 0; // ...counted with the high half
          i++;
        } else {
          byteLen[i] = encodeText(String.fromCharCode(c), charset).length; // one '?' byte
        }
      } else {
        byteLen[i] = encodeText(String.fromCharCode(c), charset).length;
      }
    }

    for (let i = 0; i < n; i++) {
      nextCost[0] = nextCost[1] = nextCost[2] = Number.MAX_SAFE_INTEGER;
      nextCount[0] = nextCount[1] = nextCount[2] = Number.MAX_SAFE_INTEGER;
      const c = text.charCodeAt(i);
      const isDigit = c >= 0x30 && c <= 0x39;
      const isAlnum = alphanumericCode(c) >= 0;

      // extend a segment ending at i in mode m by character i, or start a new segment
      for (let m = 0; m < 3; m++) {
        if (cost[m] >= Number.MAX_SAFE_INTEGER) {
          continue;
        }
        // a surrogate pair never splits: only the high half continues/switches
        if (byteLen[i] === 0 && m !== 2) {
          continue;
        }
        // continuing mode m with character i
        if ((m === 0 && isDigit) || (m === 1 && isAlnum) || m === 2) {
          const step = m === 0 ? NUMERIC_COST : m === 1 ? ALPHANUMERIC_COST : BYTE_COST * byteLen[i];
          if (better(cost[m] + step, count[m], nextCost[m], nextCount[m])) {
            nextCost[m] = cost[m] + step;
            nextCount[m] = count[m];
            from[m][i + 1] = m; // same segment continues
          }
        }
        // switching modes: close the segment at i and open mode m2 at i+1
        for (let m2 = 0; m2 < 3; m2++) {
          if (m2 === m) {
            continue;
          }
          const ok2 = m2 === 0 ? isDigit : m2 === 1 ? isAlnum : true;
          if (!ok2) {
            continue;
          }
          const header = (4 + charCountBitsForVersion(modeAt(m2), version)) * SIX;
          const step = m2 === 0 ? NUMERIC_COST : m2 === 1 ? ALPHANUMERIC_COST : BYTE_COST * byteLen[i];
          if (better(cost[m] + header + step, count[m] + 1, nextCost[m2], nextCount[m2])) {
            nextCost[m2] = cost[m] + header + step;
            nextCount[m2] = count[m] + 1;
            from[m2][i + 1] = m;
          }
        }
      }
      // swap (cost, count) with (nextCost, nextCount)
      let swap = cost;
      cost.length = 0;
      cost.push(...nextCost);
      nextCost.length = 0;
      nextCost.push(...swap);
      swap = count;
      count.length = 0;
      count.push(...nextCount);
      nextCount.length = 0;
      nextCount.push(...swap);
    }

    // pick the lexicographically smallest final state: cheapest cost first, then fewest
    // segments (which keeps equal-cost pure inputs as the single segment)
    let best = 0;
    for (let m = 1; m < 3; m++) {
      if (better(cost[m], count[m], cost[best], count[best])) {
        best = m;
      }
    }

    // backtrack: walk positions backwards, collecting the mode of each position
    const modeRun = new Array<number>(n);
    let m = best;
    for (let i = n; i > 0; i--) {
      modeRun[i - 1] = m;
      m = from[m][i];
    }

    // build the segments from consecutive equal-mode runs
    const segments: QrSegment[] = [];
    let start = 0;
    for (let i = 1; i <= n; i++) {
      if (i === n || modeRun[i] !== modeRun[start]) {
        const piece = text.slice(start, i);
        segments.push(
          modeRun[start] === 0
            ? numericSegment(piece)
            : modeRun[start] === 1
              ? alphanumericSegment(piece)
              : byteSegment(piece, charset),
        );
        start = i;
      }
    }
    return segments;
  }
}

/**
 * Lexicographic comparison of DP states: first the bit cost (in sixths of a bit), then the
 * segment count — the secondary criterion keeps an equal-cost all-byte encoding ahead of a
 * split (the plan's "prefer fewer segments" tie-break).
 */
function better(costA: number, countA: number, costB: number, countB: number): boolean {
  if (costA !== costB) {
    return costA < costB;
  }
  return countA < countB;
}

function modeAt(index: number): QrMode {
  return index === 0 ? QrMode.NUMERIC : index === 1 ? QrMode.ALPHANUMERIC : QrMode.BYTE;
}

/** Cost unit: sixths of a bit, so all per-character costs stay integral. */
const SIX = 6;
const NUMERIC_COST = 20; // 10/3 bits per digit
const ALPHANUMERIC_COST = 33; // 5.5 bits per character
const BYTE_COST = 48; // 8 bits per byte

function isAllDigits(text: string): boolean {
  if (text.length === 0) {
    return false;
  }
  for (let i = 0; i < text.length; i++) {
    const c = text.charCodeAt(i);
    if (c < 0x30 || c > 0x39) {
      return false;
    }
  }
  return true;
}

function isAllAlphanumeric(text: string): boolean {
  if (text.length === 0) {
    return false;
  }
  for (let i = 0; i < text.length; i++) {
    if (alphanumericCode(text.charCodeAt(i)) < 0) {
      return false;
    }
  }
  return true;
}

/** True when every character is a two-byte Shift-JIS value inside the Kanji ranges. */
function isAllKanji(text: string): boolean {
  if (text.length === 0) {
    return false;
  }
  for (let i = 0; i < text.length; i++) {
    if (!isKanjiValue(shiftJisValue(text.charCodeAt(i)))) {
      return false;
    }
  }
  return true;
}

function alphanumericCode(codeUnit: number): number {
  return codeUnit < ALPHANUMERIC_CODE.length ? ALPHANUMERIC_CODE[codeUnit] : -1;
}

function shiftJisValue(codeUnit: number): number {
  const sjis = SHIFT_JIS_REVERSE.get(codeUnit);
  return sjis === undefined ? -1 : sjis;
}

function isKanjiValue(code: number): boolean {
  return (
    (code >= KANJI_SJIS_FIRST && code <= KANJI_SJIS_FIRST_LAST) ||
    (code >= KANJI_SJIS_SECOND && code <= KANJI_SJIS_SECOND_LAST)
  );
}

function numericSegment(text: string): QrSegment {
  const length = text.length;
  const groups = Math.trunc((length + 2) / 3);
  const values = new Array<number>(groups);
  const widths = new Array<number>(groups);
  for (let g = 0; g < groups; g++) {
    const from = g * 3;
    const to = Math.min(from + 3, length);
    let packed = 0;
    for (let i = from; i < to; i++) {
      packed = packed * 10 + (text.charCodeAt(i) - 0x30);
    }
    const digits = to - from;
    values[g] = packed;
    widths[g] = digits === 1 ? 4 : digits === 2 ? 7 : 10;
  }
  return qrSegment(QrMode.NUMERIC, values, widths, length);
}

function alphanumericSegment(text: string): QrSegment {
  const length = text.length;
  const pairs = Math.trunc(length / 2);
  const extra = length % 2;
  const values = new Array<number>(pairs + extra);
  const widths = new Array<number>(pairs + extra);
  let index = 0;
  for (let p = 0; p < pairs; p++) {
    values[index] =
      alphanumericCode(text.charCodeAt(2 * p)) * 45 + alphanumericCode(text.charCodeAt(2 * p + 1));
    widths[index++] = 11;
  }
  if (extra === 1) {
    values[index] = alphanumericCode(text.charCodeAt(length - 1));
    widths[index] = 6;
  }
  return qrSegment(QrMode.ALPHANUMERIC, values, widths, length);
}

function kanjiSegment(text: string): QrSegment {
  const length = text.length;
  const values = new Array<number>(length);
  const widths = new Array<number>(length);
  for (let i = 0; i < length; i++) {
    const code = shiftJisValue(text.charCodeAt(i));
    const base = code <= KANJI_SJIS_FIRST_LAST ? KANJI_SJIS_FIRST : 0xc140;
    const adjusted = code - base;
    values[i] = (adjusted >>> 8) * 0xc0 + (adjusted & 0xff);
    widths[i] = 13;
  }
  return qrSegment(QrMode.KANJI, values, widths, length);
}

function byteSegment(text: string, charset: QrCharset): QrSegment {
  const encoded = encodeText(text, charset);
  const values = new Array<number>(encoded.length);
  const widths = new Array<number>(encoded.length);
  for (let i = 0; i < encoded.length; i++) {
    values[i] = encoded[i] & 0xff;
    widths[i] = 8;
  }
  return qrSegment(QrMode.BYTE, values, widths, encoded.length);
}
