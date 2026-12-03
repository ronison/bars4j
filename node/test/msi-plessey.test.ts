import { test } from "node:test";
import assert from "node:assert/strict";

import { MsiPlesseyEncoder } from "../src/encode/linear/msi-plessey-encoder.ts";
import { InvalidSymbolException } from "../src/encode/api/invalid-symbol-exception.ts";

/**
 * MSI/Plessey boundary behaviour (mirrors the Java LinearBoundaryTest MSI case): only ASCII
 * '0'..'9' encodes; letters and wide Unicode digits are rejected with InvalidSymbolException.
 */
test("MSIPlessey rejects non-digit and wide Unicode digits, encodes digits", () => {
  const encoder = new MsiPlesseyEncoder();

  assert.throws(() => encoder.encode("12a4"), InvalidSymbolException);
  // Wide Unicode digits are not ASCII '0'..'9'.
  assert.throws(() => encoder.encode("１２３"), InvalidSymbolException);
  assert.throws(() => encoder.encode(""), InvalidSymbolException);
  assert.ok(encoder.encode("1234"));
});

test("MSIPlessey computeCheckSum rejects non-digits", () => {
  const encoder = new MsiPlesseyEncoder();
  assert.throws(() => encoder.computeCheckSum("12A"), InvalidSymbolException);
  assert.equal(encoder.computeCheckSum("1234"), "4");
});
