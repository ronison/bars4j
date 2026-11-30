import { test } from "node:test";
import assert from "node:assert/strict";

import { ANCHOR_LEFT, BarcodeGenerator, CheckDigitSpec } from "../src/index.ts";

/**
 * The generic modulo builder of CheckDigitSpec and the digit-selected spec, exercised with the
 * FEBRABAN arrecadação layout (concessionárias e tributos, codes starting with 8). Mirrors
 * CheckDigitSpecModuloTest on the Java side.
 */
const FEBRABAN_MOD10 = "82210000215048200974123220154098290108605940"; // layout example, DV 1
const FEBRABAN_MOD11 = "82200000215048200974123220154098290108605940"; // layout example, DV 0 (r = 1)
const ARREC_MOD10 = "82620000215048200974123220154098290108605940";   // value identifier 6, DV 2
const ARREC_MOD11 = "82890000215048200974123220154098290108605940";   // value identifier 8, DV 9

const MOD10 = () => CheckDigitSpec.modulo(10).weights(2, 1).sumProductDigits(true).at(4);
const MOD11 = () => CheckDigitSpec.modulo(11).weights(2, 3, 4, 5, 6, 7, 8, 9).at(4);
const ARRECADACAO = CheckDigitSpec.byDigit(3).when("67", MOD10()).when("89", MOD11());

const withoutDv = (code: string) => code.slice(0, 3) + code.slice(4);

function arrecadacao() {
  return BarcodeGenerator.of("INTERLEAVED2OF5")
    .withCheckDigitSpec(ARRECADACAO)
    .withFixedLength(44)
    .withShowText(false);
}

test("moduloFebrabanMod10VectorMatches", () => {
  assert.equal(MOD10().compute(withoutDv(FEBRABAN_MOD10)), "1");
  assert.equal(MOD10().apply(withoutDv(FEBRABAN_MOD10)), FEBRABAN_MOD10);
  assert.doesNotThrow(() => MOD10().verify(FEBRABAN_MOD10));
});

test("moduloFebrabanMod11VectorMatches", () => {
  assert.equal(MOD11().compute(withoutDv(FEBRABAN_MOD11)), "0");
  assert.equal(MOD11().apply(withoutDv(FEBRABAN_MOD11)), FEBRABAN_MOD11);
});

test("moduloSelectorPicksTheRuleFromTheValueIdentifier", () => {
  assert.equal(ARRECADACAO.apply(withoutDv(ARREC_MOD10)), ARREC_MOD10);
  assert.equal(ARRECADACAO.apply(withoutDv(ARREC_MOD11)), ARREC_MOD11);
  assert.doesNotThrow(() => ARRECADACAO.verify(ARREC_MOD10));
  assert.ok(ARRECADACAO.positional());
  assert.equal(ARRECADACAO.position1(), 4);
  assert.throws(() => ARRECADACAO.apply("825" + withoutDv(ARREC_MOD10).slice(3)), /position 3/);
});

test("moduloGeneratorEncodesPayloadAndValidatesCompleteCode", () => {
  assert.equal(arrecadacao().toSvg(withoutDv(ARREC_MOD10)), arrecadacao().toSvg(ARREC_MOD10));
  assert.doesNotThrow(() => arrecadacao().toSvg(ARREC_MOD11));
  assert.equal(arrecadacao().checkSum(withoutDv(ARREC_MOD11)), "9");
  const wrong = ARREC_MOD10.slice(0, 3) + "3" + ARREC_MOD10.slice(4);
  assert.throws(() => arrecadacao().toSvg(wrong),
    /\[INTERLEAVED2OF5\] Invalid check digit at position 4: expected 2 but was 3/);
  assert.throws(() => arrecadacao().toSvg("1".repeat(42)));
});

test("moduloPresetsAreTheGenericBuilder", () => {
  assert.ok(CheckDigitSpec.gs1Mod10().equals(CheckDigitSpec.modulo(10).weights(3, 1)));
  assert.ok(CheckDigitSpec.mod10Left().equals(CheckDigitSpec.modulo(10).weights(3, 1).anchor(ANCHOR_LEFT)));
  assert.ok(CheckDigitSpec.positionalMod11(5).equals(
    CheckDigitSpec.modulo(11).weights(2, 3, 4, 5, 6, 7, 8, 9).mapResult(10, 1).mapResult(11, 1).at(5)));
  assert.equal(CheckDigitSpec.gs1Mod10().compute("400638133393"), "1");
  assert.equal(CheckDigitSpec.mod10Left().compute("123"), "6");
});

test("moduloDefaultMod11MappingDiffersFromTheBoletoMapping", () => {
  const payload = withoutDv(FEBRABAN_MOD11);
  assert.equal(CheckDigitSpec.modulo(11).weights(2, 3, 4, 5, 6, 7, 8, 9).compute(payload), "0");
  assert.equal(CheckDigitSpec.modulo(11).weights(2, 3, 4, 5, 6, 7, 8, 9)
    .mapResult(10, 1).mapResult(11, 1).compute(payload), "1");
});

test("moduloBuilderRejectsInvalidConfigurations", () => {
  assert.throws(() => CheckDigitSpec.modulo(1));
  assert.throws(() => CheckDigitSpec.modulo(10).weights());
  assert.throws(() => CheckDigitSpec.modulo(10).mapResult(11, 0));
  assert.throws(() => CheckDigitSpec.modulo(11).mapResult(10, 10));
  assert.throws(() => CheckDigitSpec.modulo(10).at(0));
  assert.throws(() => CheckDigitSpec.byDigit(3).at(4));
  assert.throws(() => CheckDigitSpec.modulo(10).when("1", CheckDigitSpec.gs1Mod10()));
  assert.throws(() => CheckDigitSpec.byDigit(4).when("6", CheckDigitSpec.modulo(10).at(4)));
  assert.throws(() => CheckDigitSpec.byDigit(3).when("6", CheckDigitSpec.byDigit(2)));
  assert.throws(() => CheckDigitSpec.byDigit(3).when("x", CheckDigitSpec.gs1Mod10()));
});

test("moduloSpecsHaveValueEquality", () => {
  assert.ok(MOD10().equals(MOD10()));
  assert.ok(!MOD10().equals(MOD10().sumProductDigits(false)));
  assert.ok(!MOD10().equals(MOD10().appended()));
  assert.ok(ARRECADACAO.equals(CheckDigitSpec.byDigit(3).when("67", MOD10()).when("89", MOD11())));
  assert.ok(!ARRECADACAO.equals(CheckDigitSpec.byDigit(3).when("6", MOD10()).when("89", MOD11())));
});
