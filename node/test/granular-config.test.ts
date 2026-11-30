import { test } from "node:test";
import assert from "node:assert/strict";

import {
  BarcodeGenerator,
  BarcodeRegistry,
  CheckDigitSpec,
  LinearBarcodeFormat,
} from "../src/index.ts";

/**
 * The granular configuration parameters that replace business-specific format ids: a generic
 * symbology (e.g. Interleaved 2 of 5) supports a business layout through
 * `withCheckDigitSpec(...)`, `withFixedLength(...)`, `withShowText(...)` — the FEBRABAN boleto
 * barcode without a dedicated BOLETO registry entry.
 */
const BANPARA_CODE = "03794819000000199900000999100650000000000402";

function boleto() {
  return BarcodeGenerator.of("INTERLEAVED2OF5")
    .withCheckDigitSpec(CheckDigitSpec.positionalMod11(5))
    .withFixedLength(44)
    .withShowText(false);
}

test("granularConfigPositionalMod11ComputesTheFebrabanDv", () => {
  const payload43 = BANPARA_CODE.slice(0, 4) + BANPARA_CODE.slice(5);
  assert.equal(boleto().checkSum(payload43), "4");
});

test("granularConfigPayloadGetsTheDvInsertedAtPosition5", () => {
  const payload43 = BANPARA_CODE.slice(0, 4) + BANPARA_CODE.slice(5);
  assert.equal(payload43.length, 43);
  const svg = boleto().toSvg(payload43);
  assert.ok(svg.startsWith("<?xml"));
  assert.ok(!svg.includes("<text"));
});

test("granularConfigCompleteCodeAcceptedAndWrongDvRejected", () => {
  // The complete Banpara code (DV 4 at position 5) is accepted.
  assert.doesNotThrow(() => boleto().toSvg(BANPARA_CODE));
  // A wrong DV at position 5 is rejected.
  const wrongDv = "03795819000000199900000999100650000000000402";
  assert.throws(() => boleto().toSvg(wrongDv), /Invalid check digit at position 5/);
  // Changing any other digit also changes the DV: caught as well.
  const otherChanged = "03794819000000199900000999100650000000000502";
  assert.throws(() => boleto().toSvg(otherChanged), /Invalid check digit/);
});

test("granularConfigAppendedMod10MatchesTheEncodersOwnChecksum", () => {
  const generator = BarcodeGenerator.of("INTERLEAVED2OF5").withCheckDigitSpec(CheckDigitSpec.gs1Mod10());
  assert.equal(generator.checkSum("987654321092"), "0");
  assert.equal(BarcodeGenerator.of("INTERLEAVED2OF5").checkSum("987654321092"), "0");
});

test("granularConfigMod10AnchoringSideMatters", () => {
  // Left anchoring weights the first digit with 3; right anchoring the last.
  assert.equal(CheckDigitSpec.mod10Left().compute("13"), "4", "1*3 + 3*1 = 6 -> 4");
  assert.equal(CheckDigitSpec.gs1Mod10().compute("13"), "0", "1*1 + 3*3 = 10 -> 0");
});

test("granularConfigFixedLengthRejectsOverlongInput", () => {
  // 45 digits can never be a payload nor a complete code: rejected outright.
  assert.throws(() => boleto().toSvg("1".repeat(45)), /at most 44/);
  // 42 digits as payload: DV insertion makes it 43, an odd count for I2of5.
  assert.throws(() => boleto().toSvg("1".repeat(42)), /Invalid text length/);
});

test("granularConfigFixedLengthValidatesItsRange", () => {
  assert.throws(() => BarcodeGenerator.of("ITF14").withFixedLength(0), /fixedLength must be >= 1/);
  assert.throws(() => BarcodeGenerator.of("ITF14").withFixedLength(-5), /fixedLength must be >= 1/);
});

test("granularConfigMatrixFormatsRejectTheParameters", () => {
  assert.throws(() => BarcodeGenerator.of("QRCODE").withCheckDigitSpec(CheckDigitSpec.gs1Mod10()), /check-digit spec/);
  assert.throws(() => BarcodeGenerator.of("QRCODE").withFixedLength(44), /fixed length/);
  assert.throws(() => BarcodeGenerator.of("QRCODE").withShowText(false), /human-readable label/);
  assert.throws(() => BarcodeGenerator.of("QRCODE").withShowCheckDigit(false), /human-readable label/);
});

test("granularConfigShowTextTogglesTheLabel", () => {
  const withLabel = BarcodeGenerator.of("INTERLEAVED2OF5").withShowText(true);
  const withoutLabel = BarcodeGenerator.of("INTERLEAVED2OF5").withShowText(false);
  assert.ok(withLabel.toSvg("9876543210921").includes("<text"));
  assert.ok(!withoutLabel.toSvg("9876543210921").includes("<text"));
});

test("granularConfigRegisteredFormatsHaveNoOverride", () => {
  const format = BarcodeRegistry.getInstance().get("INTERLEAVED2OF5") as LinearBarcodeFormat;
  assert.equal(format.checkDigitSpecOverride(), null);
});

// --- 2.0.1 fixes ---------------------------------------------------------------------------------

test("fixedLengthRejectsAPayloadMoreThanOneDigitShort", () => {
  // 41 digits + DV = 42: an even, encodable I2of5 that must not pass as a 44-digit boleto.
  assert.throws(() => boleto().toSvg("1".repeat(41)), /exactly 44/);
  assert.throws(() => BarcodeGenerator.of("INTERLEAVED2OF5").withCheckDigit(false).withFixedLength(10).toSvg("1234"));
  BarcodeGenerator.of("INTERLEAVED2OF5").withCheckDigit(false).withFixedLength(4).toSvg("1234");
  boleto().toSvg(BANPARA_CODE);
  boleto().toSvg(BANPARA_CODE.substring(0, 4) + BANPARA_CODE.substring(5));
});

test("withCheckDigitFalseTakesEffectInTheGenerator", () => {
  // The generator used to discard the format returned by withCheckDigit (no effect at all).
  const off = BarcodeGenerator.of("INTERLEAVED2OF5").withCheckDigit(false);
  assert.notEqual(off.toSvg("1234"), BarcodeGenerator.of("INTERLEAVED2OF5").toSvg("123"));
  assert.throws(() => off.toSvg("123"), /even number/);
});

test("checkDigitSpecIsRejectedWhereItWouldBeIgnoredOrChangeTheData", () => {
  for (const id of ["EAN13", "EAN8", "UPCA", "UPCE", "ITF14"]) {
    assert.throws(() => BarcodeGenerator.of(id).withCheckDigitSpec(CheckDigitSpec.positionalMod11(5)), /mandatory/, id);
  }
  assert.throws(() => BarcodeGenerator.of("CODE39").withCheckDigitSpec(CheckDigitSpec.gs1Mod10()), /ignored/);
  assert.throws(() => BarcodeGenerator.of("INTERLEAVED2OF5").withCheckDigit(false)
    .withCheckDigitSpec(CheckDigitSpec.gs1Mod10()), /ignored/);
  BarcodeGenerator.of("EAN13").withCheckDigitSpec(null);
});

test("turningTheCheckDigitOffDropsTheSpec", () => {
  const off = boleto().withCheckDigit(false);
  const wrongDv = BANPARA_CODE.substring(0, 4) + "9" + BANPARA_CODE.substring(5);
  off.toSvg(wrongDv); // encoded verbatim, no stale spec validation
});

test("checkDigitSpecRejectsNonNumericPayloads", () => {
  assert.throws(() => CheckDigitSpec.positionalMod11(5).compute("A" + "1".repeat(42)), /numeric/);
  assert.throws(() => CheckDigitSpec.gs1Mod10().compute("12-34"), /numeric/);
  assert.throws(() => boleto().checkSum("A" + "1".repeat(42)), /numeric/);
  assert.throws(() => boleto().toSvg("A" + BANPARA_CODE.substring(1)), /numeric/);
});
