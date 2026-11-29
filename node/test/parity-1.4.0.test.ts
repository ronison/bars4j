import { test } from "node:test";
import assert from "node:assert/strict";

import {
  BarcodeGenerator,
  BarcodeRegistry,
  BoletoEncoder,
  CodabarEncoder,
  linearDefaults,
  LinearBarcodeFormat,
  matrixDefaults,
  QrEccLevel,
  QRCodeEncoder,
} from "../src/index.ts";

/**
 * 1.4.0 parity tests, mirroring the Java suite additions: ECI/AUTO charset, charset/ECC options,
 * withCheckDigit (BOLETO included), RenderSpec 0 sentinel, whitespace rejection and Codabar
 * start/stop.
 */

// --- QRCode: ECI + auto charset ---

test("qrRejectsEmptyInput", () => {
  assert.throws(() => new QRCodeEncoder().encode(""), UnsupportedTextError("Text must not be empty"));
});

test("aztecRejectsEmptyInput", async (t) => {
  const { AztecEncoder } = await import("../src/encode/matrix/aztec-encoder.ts");
  assert.throws(() => new AztecEncoder().encode(""), UnsupportedTextError("Text must not be empty"));
});

test("qrAutoCharsetKeepsNonLatin1CharactersWithAnEci", () => {
  const encoder = new QRCodeEncoder().withCharset(QRCodeEncoder.AUTO_CHARSET);
  // "é" is two bytes in UTF-8; the ECI announcement adds 12 bits to the header.
  const symbol = encoder.encode("é");
  assert.ok(symbol.widthInModules() > 0);
  // The same text encodes with the default (Latin-1) path at a possibly different size.
  const latin = new QRCodeEncoder().withCharset("ISO-8859-1").encode("é");
  assert.ok(latin.widthInModules() > 0);
});

test("qrExplicitLatin1RejectsNonEncodableText", () => {
  const encoder = new QRCodeEncoder().withCharset("ISO-8859-1");
  assert.throws(() => encoder.encode("\u3053"), UnsupportedTextError("ISO-8859-1"));
});

test("qrCharsetAndEccOptionsAreAvailable", () => {
  const encoder = new QRCodeEncoder();
  const withCharset = encoder.withCharset(QRCodeEncoder.AUTO_CHARSET);
  const withEcc = withCharset.withEcc(QrEccLevel.H);
  assert.equal(withEcc.eccLevel(), QrEccLevel.H);
});

test("generatorCharsetEcc", () => {
  const generator = BarcodeGenerator.of("QRCODE").withCharset(QRCodeEncoder.AUTO_CHARSET).withEcc(QrEccLevel.Q);
  const image = generator.toImage("Generator charset/ECC");
  assert.ok(image.width > 0 && image.height > 0);
  assert.throws(() => BarcodeGenerator.of("EAN13").withCharset("UTF-8"), /charset choice/);
  assert.throws(() => BarcodeGenerator.of("EAN13").withEcc(QrEccLevel.M), /ECC level choice/);
});

// --- withCheckDigit / BOLETO ---

test("boletoEncoderComputesThePositionalDv", () => {
  const encoder = new BoletoEncoder();
  // Banpara vector: DV 4 lives at position 5.
  const code = "03794819000000199900000999100650000000000402";
  assert.equal(encoder.computeCheckSum(code.slice(0, 4) + code.slice(5)), "4");
  assert.equal(encoder.applyCheckDigit(code.slice(0, 4) + code.slice(5)), code);
  assert.equal(encoder.completeLength(), 44);
  assert.equal(encoder.encode(code).widthInModules() > 0, true);
  assert.throws(() => encoder.encode(code.slice(0, 43)), /exactly 44 digits/);
  // A wrong DV at position 5 is rejected.
  const wrong = code.slice(0, 4) + "5" + code.slice(5);
  assert.throws(() => encoder.encode(wrong), /Invalid general check digit/);
});

test("boletoFormatRoundTrip", () => {
  const code = "03794819000000199900000999100650000000000402";
  const generator = BarcodeGenerator.of("BOLETO");
  const svg = generator.toSvg(code.slice(0, 43));
  assert.ok(svg.includes("<svg"));
  // A 44-digit input is validated (and kept verbatim).
  const svg44 = BarcodeGenerator.of("BOLETO").toSvg(code);
  assert.ok(svg44.includes("<svg"));
  // The checkSum input is the 44-digit code without position 5 (not the first 43 digits).
  const payload = code.slice(0, 4) + code.slice(5);
  assert.equal(BarcodeGenerator.of("BOLETO").checkSum(payload), "4");
  // FEBRABAN is an alias of the same format.
  assert.ok(BarcodeRegistry.getInstance().contains("FEBRABAN"));
});

test("withCheckDigitPolicy", () => {
  // Optional check digit: can be turned off (and back on).
  const i2of5 = BarcodeGenerator.of("INTERLEAVED2OF5").withCheckDigit(false).withCheckDigit(true);
  const svg = i2of5.toSvg("9876543210921");
  assert.ok(svg.includes("<svg"));
  // Mandatory check digit: cannot be turned off.
  assert.throws(() => BarcodeGenerator.of("EAN13").withCheckDigit(false), /mandatory/);
  assert.throws(() => BarcodeGenerator.of("BOLETO").withCheckDigit(false), /mandatory/);
  // No external check digit: the call is rejected.
  assert.throws(() => BarcodeGenerator.of("CODE39").withCheckDigit(false), /no external check digit/);
});

// --- whitespace rejection ---

test("linearRejectsLeadingAndTrailingWhitespace", () => {
  assert.throws(() => BarcodeGenerator.of("EAN13").toSvg(" 789100031550"), /whitespace/);
  assert.throws(() => BarcodeGenerator.of("EAN13").toSvg("789100031550 "), /whitespace/);
  assert.throws(() => BarcodeGenerator.of("CODE128").toSvg(" Bars4J"), /whitespace/);
  assert.throws(() => BarcodeGenerator.of("BOLETO").toSvg(" 03794819000000199900000999100650000000000402"), /whitespace/);
});

test("matrixRejectsLeadingAndTrailingWhitespace", () => {
  assert.throws(() => BarcodeGenerator.of("QRCODE").toSvg(" Bars4J"), /whitespace/);
  assert.throws(() => BarcodeGenerator.of("QRCODE").toSvg("Bars4J "), /whitespace/);
  assert.throws(() => BarcodeGenerator.of("DATAMATRIX").toSvg(" Bars4J"), /whitespace/);
  // Inner spaces stay valid.
  assert.doesNotThrow(() => BarcodeGenerator.of("QRCODE").toSvg("Bars4J QRCode"));
});

// --- RenderSpec 0 sentinel ---

test("renderSpecZeroSentinelUsesFormatGeometry", () => {
  const spec = linearDefaults();
  assert.equal(spec.barWidth, 0);
  assert.equal(spec.barHeight, 0);
  const matrix = matrixDefaults();
  assert.equal(matrix.moduleSize, 0);
  // A non-zero value overrides the registered geometry.
  const custom = BarcodeGenerator.of("EAN13").with({ ...spec, barWidth: 3, barHeight: 90 });
  const image = custom.toImage("789100031550");
  assert.ok(image.width > 0 && image.height > 0);
  // Matrix fallback: 0 falls back to the historical default of 4.
  const qr = BarcodeGenerator.of("QRCODE").toImage("sentinel");
  assert.ok(qr.width > 0 && qr.height > 0);
});

// --- Codabar start/stop ---

test("codabarUsesSuppliedStartAndStop", () => {
  const encoder = new CodabarEncoder();
  // "A40156C" encodes payload 40156 between A and C.
  const supplied = encoder.encode("A40156C");
  const wrapped = encoder.encode("40156");
  // The historical default wraps in A...B; different start/stop means different elements.
  assert.notDeepEqual(supplied.elements, wrapped.elements);
  // Same start/stop as the default (A...B) reproduces the wrapped encoding.
  assert.deepEqual(encoder.encode("A40156B").elements, wrapped.elements);
  // Start/stop without a payload is rejected.
  assert.throws(() => encoder.encode("AB"), /Invalid text length/);
  // Lowercase start/stop is accepted.
  assert.deepEqual(encoder.encode("a40156c").elements, supplied.elements);
});

function UnsupportedTextError(fragment: string): (e: unknown) => boolean {
  return (e: unknown) => {
    const name = (e as { name?: string; message?: string }).name ?? "";
    const message = (e as { message?: string }).message ?? "";
    return name === "UnsupportedTextException" && message.includes(fragment);
  };
}
