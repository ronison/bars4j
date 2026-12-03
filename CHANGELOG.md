# Changelog

All notable changes to Bars4J are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/); versioning follows
[SemVer](https://semver.org/) (public API compatibility).

## [2.2.0] — 2026-12-03

### Changed

- **The QRCode encoder now uses optimal mixed-mode segmentation** (Java and Node): mixed-alphabet
  text is split into numeric/alphanumeric/byte segments with the minimal bit cost for the symbol
  version, so mixed-text symbols can be smaller than before (same content, still ISO 18004; pure
  inputs — only digits, only alphanumeric, only Kanji — keep producing exactly the single-segment
  symbol).
- **`RenderSpec` gains `builder()`/`toBuilder()`** (Java and Node): a stepwise builder with the
  same defaults (geometry 0 "use the format's registered geometry", black on white, quiet zone
  10, 14px label) that goes through the validating canonical constructor; `toBuilder()` derives
  from an existing spec. The canonical constructor and the convenience presets are unchanged.
- **`org.bars4j.symbol` is now public API** (Java): the package is exported in `module-info.java`
  and is covered by the compatibility guarantees — `BarcodeSymbol`, `LinearSymbol` and
  `MatrixSymbol` appear in the signatures of exported types (`LinearEncoder`, `MatrixEncoder`,
  `FormatSpec.kind()`), so modular applications can now write their own encoders and use
  `FormatSpec.kind()`. It moves out of the internal-packages list in `AGENTS.md` §9.
- **`java.desktop` is now a `requires transitive` dependency** of the `org.bars4j` module:
  `BufferedImage`/`Color` appear in the exported API signatures, so modules that read the API no
  longer have to name `java.desktop` themselves.

### Fixed

- **The license text now ships with the packages** (Apache-2.0 section 4a): the jar carries
  `META-INF/LICENSE` and the npm tarball carries `LICENSE` (copied from the repository root by a
  `prepack` script; the Node CI fails if it is missing from `npm pack`). Up to 2.1.0 the
  published artifacts referenced the license only in their metadata.

## [2.1.0] — 2026-11-30

### Changed

- **License changed from LGPL-2.1-or-later to Apache License 2.0** (Java and Node): the repository
  `LICENSE`, the Maven POM license block, the npm package and the badges now reference Apache 2.0.
  The legacy headers of the demo/utility classes inherited from the 2005 project now carry the
  Apache boilerplate with the original copyright preserved. Released versions up to 2.0.2 remain
  LGPL (published artifacts are immutable).

## [2.0.2] — 2026-11-30

### Added

- **Configurable modulo check digits on `CheckDigitSpec`** (Java and Node): `modulo(n)` with
  `weights(...)`, `anchor(...)`, `sumProductDigits(...)`, `mapResult(raw, digit)` and `at(position)`
  / `appended()`, plus `byDigit(position).when(digits, spec)` to pick the rule from a digit of the
  code, and `verify(code)`. This covers the FEBRABAN arrecadação barcode (concessionárias e
  tributos, codes starting with 8), whose general DV at position 4 is mod 10 or mod 11 depending
  on the value identifier at position 3:

  ```java
  CheckDigitSpec arrecadacao = CheckDigitSpec.byDigit(3)
          .when("67", CheckDigitSpec.modulo(10).weights(2, 1).sumProductDigits(true).at(4))
          .when("89", CheckDigitSpec.modulo(11).weights(2, 3, 4, 5, 6, 7, 8, 9).at(4));
  ```

  `gs1Mod10()`, `mod10Left()`, `mod10(anchor)` and `positionalMod11(p)` are now presets of the
  generic builder; their results, equality and the rendered output are unchanged.

## [2.0.1] — 2026-11-30

### Fixed

- **`withFixedLength` now applies to the complete code**: a payload more than one check value
  short was completed and encoded (`withFixedLength(44)` accepted 41 digits as a 42-digit
  "boleto"); with the check digit off, shorter text was not checked at all. Both are rejected now.
- **`withCheckDigitSpec` no longer silently ignored or rewriting data**: mandatory check digits
  (EAN, UPC, ITF-14) reject a spec (it changed the GTIN content), and formats without an external
  check digit turned on (Code 39, Codabar, or after `withCheckDigit(false)`) reject it instead of
  ignoring it. `withCheckDigit(false)` drops a previously set spec.
- **`CheckDigitSpec.compute` validates the payload**: non-numeric input used to yield a wrong digit
  in Java and `"NaN"` in Node; a 44-digit code with a letter was reported as a wrong DV.
- **Node `BarcodeGenerator.withCheckDigit` had no effect**: the copy returned by the format was
  discarded and the generator itself returned.

## [2.0.0] — 2026-11-29

### Removed

- **`BOLETO`/`FEBRABAN` format ids** (breaking, 2.0.0-bound): business-specific ids are gone from
  the registry. The FEBRABAN boleto barcode is now configured on a generic symbology through the
  granular parameters (see Added below):
  `BarcodeGenerator.of("INTERLEAVED2OF5").withCheckDigitSpec(CheckDigitSpec.positionalMod11(5))
  .withFixedLength(44).withShowText(false)` produces the same symbol as the old `BOLETO` format
  (verified against the Banpara vector and by ZXing round-trip). `BoletoEncoder` was deleted; the
  `LinearEncoder.applyCheckDigit` hook remains for custom encoders.

### Added

- **`CheckDigitSpec`** (`org.bars4j.format`): the external check-digit strategy as data —
  `NONE`, `gs1Mod10()`/`mod10Right()`/`mod10Left()` (appended digit) and `positionalMod11(position)`
  (a modulo-11 digit, weights 2-9, living inside the code at a fixed position — the FEBRABAN
  general DV shape).
- **Granular linear configuration** on `BarcodeGenerator` and `LinearBarcodeFormat` (Java and
  `@bars4j/core`): `withCheckDigitSpec(CheckDigitSpec)` replaces the encoder's check-digit
  computation (a `null` restores it), `withFixedLength(Integer)` pins the complete-symbol length
  (an exact-length input is kept verbatim and validated; longer input is rejected outright,
  shorter input gets the check digit applied), `withShowText(boolean)` and
  `withShowCheckDigit(boolean)` control the human-readable label. Matrix formats reject the calls.
  Accessors: `checkDigitSpec()`/`fixedLength()` (Java), `checkDigitSpecOverride()`/`fixedLengthValue()` (Node).

### Fixed

- **Node `@bars4j/core` Interleaved 2 of 5 silently dropped the last digit of an odd-length
  input** (`Math.trunc(length/2)` pairs): parity bug found while porting the granular parameters;
  the odd-length input is now rejected like Java.
- **Codabar B/C start/stop patterns were swapped**: the pattern table listed C before B, so
  `"A40156B"` was read by scanners as `A40156C` and `"C123D"` as `B123D`. Patterns now follow
  ANSI/AIM BC3 (A=0011010, B=0101001, C=0001011, D=0001110). The default wrap of text without
  start/stop is unchanged on the wire; it was always `A...B` (the 1.4.0 notes wrongly said `A...C`).
- **QRCode Kanji with the auto charset**: 1.4.0 announced a UTF-8 ECI before Kanji-mode segments,
  so ECI-aware decoders (zxing-cpp, many phone scanners) returned garbage. The ECI is now emitted
  only for byte-mode segments; Kanji symbols are again identical to 1.3.0 (golden `QRCODE-6`
  restored).

## [1.4.0] — 2026-11-29

### Fixed

- **QRCode ECI header** (also released as patch 1.3.1): the ECI segment started with the 4-bit
  terminator `0000` instead of the mode indicator `0111` (ISO/IEC 18004 §7.4.2.2), making every QR
  with a non-default charset unreadable. UTF-8/UTF-16/ASCII charsets now round-trip with ZXing.
- **QRCode empty input** now throws `UnsupportedTextException` (it used to produce an empty
  version-1 symbol); Aztec follows the same policy. Data Matrix and PDF417 already rejected it.
- **Whitespace boundaries:** text starting or ending with whitespace is rejected with a checked
  exception on every format (it almost always indicates a data-entry mistake); inner spaces stay
  valid where the format accepts them.
- **Codabar start/stop:** A, B, C, D are the Codabar start/stop characters. Text that begins and
  ends with one of them (case-insensitive) uses them as start/stop (`"A40156B"`, `"C123D"`);
  other text keeps the historical `A...B` default. A letter in the middle stays rejected.
- Error messages across the linear encoders: "suported" → "supported".

### Added

- **`withCheckDigit(boolean)`** on `BarcodeGenerator`: turns the external check digit of the
  *optional* formats (Interleaved 2 of 5, Standard/IATA/Matrix/Datalogic 2 of 5, Code 11, MSI)
  on or off. EAN, UPC, ITF-14 and BOLETO have a mandatory check digit and reject
  `withCheckDigit(false)` with `IllegalArgumentException`.
- **`BOLETO` format** (alias `FEBRABAN`): the FEBRABAN boleto barcode — an Interleaved 2 of 5
  symbol of exactly 44 numeric digits, general DV (modulo 11, weights 2-9) at position 5,
  no human-readable label. A 43-digit payload gets the DV inserted at position 5; a 44-digit code
  is validated. Round-trips with ZXing as ITF.
- **QR charset and ECC in the public API**: `withCharset(Charset)` (QRCode, Aztec) and
  `withEcc(QrEccLevel)` on `BarcodeGenerator`. The registered `QRCODE` format uses
  `QRCodeEncoder.AUTO_CHARSET`: text that fits ISO-8859-1 encodes without an ECI, anything else
  switches to UTF-8 with an ECI (no more silent `?` substitution). An explicit ISO-8859-1 rejects
  non-encodable text with `UnsupportedTextException`. `QrEccLevel` moved to the exported
  `org.bars4j.encode.api` package.
- **Linear dimensions honoured**: `barWidth` (px per narrow module), `barHeight` and `wideRatio`
  of the `RenderSpec` are applied by the linear formats when non-zero; `0` is a sentinel meaning
  "use the format's registered geometry" (the historical behaviour, and what the presets use).
- **`withResolution(int dpi, double xDimensionMm)`** on `BarcodeGenerator`: computes the px per
  module from the print resolution (rounded, no anti-aliasing).
- **`toPng(String text, int dpi)`** on `BarcodeGenerator`: PNG with the DPI stored in the image
  metadata (pHYs chunk).

### Changed

- Docs: README/AGENTS.md coordinate updated to 1.4.0 with a Maven Central badge; AGENTS.md gained
  the charset policy, the `BOLETO`/`withCheckDigit` section, the dimension/DPI control, the
  empty/whitespace policy and an optional-check-digit column in the format table.
- **Node port parity** (`@bars4j/core` 1.4.0): the TypeScript port mirrors the Java 1.4.0
  behaviour — QRCode ECI announcement and auto charset, `withCharset`/`withEcc` (with
  `QrEccLevel` re-exported from the API package), `withCheckDigit` plus the `BOLETO`/`FEBRABAN`
  format with the positional DV (`applyCheckDigit` hook on `LinearEncoder`), the `RenderSpec`
  0 sentinel with the linear geometry honoured, whitespace/empty rejection and the Codabar
  start/stop handling. The QR Kanji golden fixture was regenerated from the registered
  (auto-charset) Java format.

## [1.3.1] — patch

### Fixed

- QRCode ECI header: the ECI segment started with `0000` (terminator) instead of `0111` (mode
  indicator), producing unreadable symbols for charsets other than ISO-8859-1.

## [1.3.0]

### Added

- Unified registry/generator API (`BarcodeGenerator.of(id)`), standalone SVG documents and
  inline-embeddable HTML snippets, self-contained QRCode/Data Matrix/PDF417/Aztec encoders,
  `RenderSpec` colours/quiet-zone/font-size honoured on every output path, DoS hardening
  (text-length cap and dimension bounds).

[Unreleased]: https://github.com/ronison/bars4j/compare/2.2.0...HEAD
[2.2.0]: https://github.com/ronison/bars4j/compare/2.1.0...2.2.0
[2.1.0]: https://github.com/ronison/bars4j/releases/tag/pr-2.1.0
[2.0.2]: https://github.com/ronison/bars4j/releases/tag/pr-2.0.2
[2.0.1]: https://github.com/ronison/bars4j/releases/tag/pr-2.0.1
[2.0.0]: https://github.com/ronison/bars4j/releases/tag/pr-2.0.0
[1.4.0]: https://github.com/ronison/bars4j/releases/tag/pr-1.4.0
[1.3.1]: https://github.com/ronison/bars4j/compare/1.3.0...1.3.1
[1.3.0]: https://github.com/ronison/bars4j/releases/tag/v1.3.0
