import { test } from "node:test";
import assert from "node:assert/strict";

import { QRCodeEncoder } from "../src/encode/matrix/qr-code-encoder.ts";
import { QrSegmentEncoder } from "../src/encode/matrix/qr/qr-segment-encoder.ts";
import { QrMode } from "../src/encode/matrix/qr/qr-mode.ts";
import { charCountBitsForVersion } from "../src/encode/matrix/qr/qr-mode.ts";
import { dataBitLength } from "../src/encode/matrix/qr/qr-segment.ts";
import { QrEccLevel } from "../src/encode/api/qr-ecc-level.ts";

/**
 * Mixed-mode QR segmentation (item 4 of the 2.2.0 plan, Node mirror): the text is split into
 * segments of different modes with minimal bit cost, the symbol never grows, and the five texts
 * of the plan's table stay within the zxing-cpp width column.
 */

const TABLE: Array<[string, number]> = [
  ["HELLO WORLD 1234567890123456789012345678901234567890", 29],
  ["https://example.com/path?id=1234567890123456&token=ABCDEFGHIJKLMNOP", 33],
  ["0123456789".repeat(30) + "abc", 49],
  ["ABCDEFGHIJ".repeat(15) + "1234567890".repeat(15), 53],
  ["mixed Case TEXT 1234567890 ABCDEFGH".repeat(4), 45],
];

test("mixed texts stay within the zxing-cpp widths", () => {
  for (const [text, expected] of TABLE) {
    const symbol = new QRCodeEncoder(QrEccLevel.M).encode(text);
    assert.ok(
      symbol.widthInModules() <= expected,
      `width ${symbol.widthInModules()} > ${expected} for '${preview(text)}'`,
    );
  }
});

test("pure inputs keep producing the single segment", () => {
  const inputs = ["1234567890", "HELLO WORLD 1234", "plain byte text"];
  for (const text of inputs) {
    const optimal = QrSegmentEncoder.encodeOptimal(text, "ISO-8859-1", 10);
    assert.equal(optimal.length, 1, `split for pure input '${text}'`);
    const single = QrSegmentEncoder.encode(text, "ISO-8859-1");
    assert.equal(optimal[0].mode, single.mode, `mode changed for pure input '${text}'`);
  }
});

test("mixed split never costs more bits than the single segment", () => {
  // "0123456789abc" splits into numeric + byte at every version; the split must never cost
  // more than the all-byte stream of the same text.
  const text = "0123456789abc";
  for (let version = 1; version <= 10; version++) {
    const segments = QrSegmentEncoder.encodeOptimal(text, "ISO-8859-1", version);
    assert.ok(segments.length >= 2, `expected a split at v${version}`);
    const splitBits = segments.reduce(
      (total, s) => total + 4 + charCountBitsForVersion(s.mode, version) + dataBitLength(s),
      0,
    );
    const allByteBits = 4 + charCountBitsForVersion(QrMode.BYTE, version) + text.length * 8;
    assert.ok(
      splitBits <= allByteBits,
      `split (${splitBits}) cost more than all-byte (${allByteBits}) at v${version}`,
    );
  }
});

function preview(text: string): string {
  return text.length <= 28 ? text : text.slice(0, 28) + "...";
}
