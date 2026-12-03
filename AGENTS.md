# AGENTS.md — Bars4J integration guide for AI agents

This file gives coding agents everything needed to integrate and use **Bars4J** correctly in
Java systems. Treat it as the fast path; the javadoc and the tests are the source of truth.

## 1. What Bars4J is

- Pure-Java barcode library. Requires **JDK 17+**. The only runtime dependency is the JDK's
  `java.desktop` module (AWT rendering). No ZXing, no third-party jars.
- Encodes **20 linear (1D)** and **4 matrix (2D)** formats.
- Outputs: AWT `BufferedImage`, standalone SVG document, and an inline-embeddable HTML/SVG snippet.
- Also available for Node.js/TypeScript as `@bars4j/core` (same entry-point design).

**Install (Maven):**

```xml
<dependency>
  <groupId>io.github.ronison</groupId>
  <artifactId>bars4j</artifactId>
  <version>2.1.0</version> <!-- check the latest release -->
</dependency>
```

Or download the jar from the [releases page](https://github.com/ronison/bars4j/releases).

## 2. 30-second integration

```java
import java.awt.image.BufferedImage;
import org.bars4j.api.BarcodeGenerator;

BufferedImage img  = BarcodeGenerator.of("QRCODE").toImage("https://example.com");
String svg         = BarcodeGenerator.of("EAN13").toSvg("789100031550");
String html        = BarcodeGenerator.of("CODE128").toHtml("Bars4J-128", 300, 100);
String check       = BarcodeGenerator.of("EAN13").checkSum("789100031550"); // "7"
```
There is a single entry point: `BarcodeGenerator.of(formatId)` returns an **immutable** generator.
Apply options with `.with(RenderSpec)`. Every output method throws the **checked**
`BarcodeException` — always handle it.

To write a PNG file use standard JDK APIs (the library's own `ImageUtil` is internal API):

```java
try (var out = new FileOutputStream("qr.png")) {
    javax.imageio.ImageIO.write(img, "png", out);
}
```

## 3. Format ids (the registry)

Lookups are **case-insensitive and trimmed**. List all ids with
`BarcodeRegistry.getInstance().ids()`; test membership with `contains(id)`.

| id | Name | Kind | Check digit | HRI text¹ | Notes |
|---|---|---|---|---|---|
| `EAN13` | EAN-13 | 1D | ✓ | ✓ | payload 12 / complete 13 digits |
| `EAN8` | EAN-8 | 1D | ✓ | ✓ | payload 7 / complete 8 digits |
| `EAN5` | EAN-5 | 1D | — | ✓ | 5-digit add-on, no check digit |
| `UPCA` | UPC-A | 1D | ✓ | ✓ | payload 11 / complete 12 digits |
| `UPCE` | UPC-E | 1D | ✓ | ✓ | payload 7 / complete 8 digits |
| `CODABAR` | Codabar | 1D | — | ✓ | |
| `CODE39` | Code 39 | 1D | — | ✓ | |
| `CODE39EXT` | Code 39 Extended | 1D | — | ✓ | full ASCII |
| `CODE93` | Code 93 | 1D | ✓ | ✓ | |
| `CODE93EXT` | Code 93 Extended | 1D | ✓ | ✓ | full ASCII |
| `CODE128` | Code 128 | 1D | —² | ✓ | check char computed and appended internally |
| `CODE11` | Code 11 | 1D | ✓ | ✓ | |
| `MSIPLESSEY` | MSI Plessey | 1D | ✓ | ✓ | |
| `STANDARD2OF5` | Standard 2 of 5 | 1D | ✓ | ✓ | |
| `IATA2OF5` | IATA 2 of 5 | 1D | ✓ | ✓ | |
| `INTERLEAVED2OF5` | Interleaved 2 of 5 | 1D | ✓ | ✓ | |
| `ITF14` | ITF-14 | 1D | ✓ | ✓ | GS1 bearer bars; HRI mask `0 00 00000 00000 0`; payload 13 / complete 14 |
| `MATRIX2OF5` | Matrix 2 of 5 | 1D | ✓ | ✓ | |
| `DATALOGIC2OF5` | Datalogic 2 of 5 | 1D | ✓ | ✓ | |
| `POSTNET` | PostNet | 1D | ✓ | — | height-coded bars, draws no label |
| `QRCODE` | QRCode | 2D | — | — | versions 1-40, ECC L/M/Q/H (default M, auto charset), numeric/alphanumeric/byte/kanji modes with mixed-mode segmentation |
| `DATAMATRIX` | Data Matrix | 2D | — | — | ECC200, square + rectangular symbols, ISO-8859-1 input |
| `PDF417` | PDF417 | 2D | — | — | text/byte/numeric compaction (auto), ECC levels 0-8 |
| `AZTEC` | Aztec | 2D | — | — | compact/full symbols, auto layer + ECC selection, ECI-aware |

¹ HRI = human-readable interaction interval: the label drawn under the symbol.
² `CODE128` has no *external* check digit: `checkSum()` returns an empty string (the check
character is computed and appended internally during encoding).

**Check-digit duality (important):** for formats with an external check digit the input may be
given as *payload only* (the digit is computed and appended) or as the *complete code* (the digit
is validated and kept verbatim; a wrong digit throws `InvalidSymbolException`).

**Optional check digits:** the formats with an *optional* external check digit (Interleaved 2 of 5,
Standard/IATA/Matrix/Datalogic 2 of 5, Code 11, MSI) accept `withCheckDigit(false)` on
`BarcodeGenerator` to encode the payload verbatim. EAN, UPC and ITF-14 have a *mandatory*
check digit: `withCheckDigit(false)` throws `IllegalArgumentException`.

**Business layouts via parameters (no dedicated format ids):** there is no `BOLETO`/`FEBRABAN`
registry entry (removed in 2.0.0). The FEBRABAN boleto barcode — an Interleaved 2 of 5 symbol of
exactly 44 numeric digits with the general DV (modulo 11, weights 2-9, result 1 for remainders
0/1/10) inside the number at position 5, no HRI — is configured on the generic symbology:

```java
import org.bars4j.format.CheckDigitSpec;

BarcodeGenerator boleto = BarcodeGenerator.of("INTERLEAVED2OF5")
        .withCheckDigitSpec(CheckDigitSpec.positionalMod11(5))  // general DV at position 5
        .withFixedLength(44)                                    // complete-code length
        .withShowText(false);                                   // no HRI
String svg = boleto.toSvg("03794819000000199900000999100650000000000402"); // 44-digit code (validated)
String dv  = boleto.checkSum("0379819000000199900000999100650000000000402"); // DV over the 43-digit payload (the code without position 5) -> "4"
```

A 43-digit payload (the code without position 5) gets the DV inserted at position 5; a 44-digit
code is validated (`InvalidSymbolException` on a wrong DV); input longer than the fixed length is
rejected outright. The same parameter set works on the Node port (`@bars4j/core`):
`withCheckDigitSpec`/`withFixedLength`/`withShowText` on `BarcodeGenerator`, with `CheckDigitSpec`
exported from the package root (`checkDigitSpecOverride()`/`fixedLengthValue()` are the accessors
there). `CheckDigitSpec` also offers `gs1Mod10()`/`mod10Right()`/`mod10Left()` (appended mod-10)
and `NONE`.

Other layouts are built with the generic modulo builder — `modulo(n)` plus `weights(...)`,
`anchor(ANCHOR_RIGHT|ANCHOR_LEFT)`, `sumProductDigits(true)` (products reduced to their digit sum),
`mapResult(raw, digit)` (raw = `n - sum % n`; by default 10 or more become 0) and `at(position)`
(inside the code; appended by default) — and `byDigit(position).when(digits, spec)` to choose the
rule from a digit of the code. The FEBRABAN arrecadação barcode (concessionárias e tributos,
44 digits starting with 8, general DV at position 4, rule chosen by the value identifier at
position 3):

```java
CheckDigitSpec arrecadacao = CheckDigitSpec.byDigit(3)
        .when("67", CheckDigitSpec.modulo(10).weights(2, 1).sumProductDigits(true).at(4))
        .when("89", CheckDigitSpec.modulo(11).weights(2, 3, 4, 5, 6, 7, 8, 9).at(4));
BarcodeGenerator conta = BarcodeGenerator.of("INTERLEAVED2OF5")
        .withCheckDigitSpec(arrecadacao).withFixedLength(44).withShowText(false);
```

`positionalMod11(p)` is the same builder with `mapResult(10, 1).mapResult(11, 1).at(p)` (the boleto
rule); `CheckDigitSpec.verify(code)` validates a complete code on its own.

UPC conversions: `UpcaEncoder.convertUPCAtoUPCE(...)` and `UpceEncoder.convertUPCEtoUPCA(...)`
(obtain encoders via `LinearBarcodeFormat` or register-level access; they live in the exported
`org.bars4j.encode.api`/`org.bars4j.encode.linear` packages — the latter only on the classpath,
see §9).

## 4. Output API (`BarcodeGenerator`)

| Method | Returns | Use for |
|---|---|---|
| `toImage(String)` | `BufferedImage` | AWT painting, printing, PNG/JPEG via `ImageIO` |
| `toSvg(String)` | `String` | Standalone SVG **document** (XML prologue, fixed canvas) |
| `toHtml(String)` | `String` | Inline SVG **snippet** for web pages: no prologue, `viewBox` (scales with container), `role="img"`, `aria-label` |
| `toHtml(String, int w, int h)` | `String` | Same snippet with explicit display size in px (geometry preserved via `viewBox`) |
| `toPng(String, int dpi)` | `byte[]` | PNG with the DPI stored in the image metadata (pHYs chunk) |
| `checkSum(String)` | `String` | The external check value; empty string when the format has none |
| `with(RenderSpec)` | `BarcodeGenerator` | Options for the next render |
| `withCheckDigit(boolean)` | `BarcodeGenerator` | Turn the optional external check digit on/off (see §3) |
| `withCheckDigitSpec(CheckDigitSpec)` | `BarcodeGenerator` | Replace the check-digit strategy on a linear format (business layouts; see §3) |
| `withFixedLength(Integer)` | `BarcodeGenerator` | Pin the complete-symbol length of a linear format (see §3) |
| `withShowText(boolean)` | `BarcodeGenerator` | Draw or suppress the human-readable label of a linear format |
| `withShowCheckDigit(boolean)` | `BarcodeGenerator` | Include the check digit in (or drop it from) the label |
| `withResolution(int dpi, double xDimMm)` | `BarcodeGenerator` | Linear shortcut: px per module from the print resolution |
| `withCharset(Charset)` | `BarcodeGenerator` | Byte-mode charset for QRCode (also `AUTO_CHARSET`) and Aztec |
| `withEcc(QrEccLevel)` | `BarcodeGenerator` | QRCode error correction level (L/M/Q/H) |
| `format()` | `FormatSpec` | Metadata (id, display name, capabilities) |

All render methods throw `BarcodeException` (checked). `withCharset`/`withEcc` throw
`UnsupportedOperationException` on formats without the corresponding option (Data Matrix, PDF417,
linear formats); `withCheckDigit` throws `IllegalArgumentException` where the check digit is
mandatory or absent; the granular linear parameters (`withCheckDigitSpec`, `withFixedLength`,
`withShowText`, `withShowCheckDigit`) throw `IllegalArgumentException` on matrix formats.

## 5. RenderSpec (rendering options)

**Recommended:** the stepwise builder (unset fields keep the defaults — geometry 0 "use the
format's registered geometry", black on white, quiet zone 10, 14px label; `build()` calls the
canonical constructor, so every bound validation applies):

```java
RenderSpec spec = RenderSpec.builder()
        .barWidth(2).barHeight(80).wideRatio(3.0)   // LINEAR symbols
        .moduleSize(6)                              // MATRIX symbols
        .foreground(Color.BLACK).background(Color.WHITE)
        .quietZone(10).fontSize(14)
        .build();
```

Derive from an existing spec with `spec.toBuilder().barWidth(4).build()`. The 8-argument
canonical constructor remains the complete form:

```java
RenderSpec spec = new RenderSpec(
        1,                          // barWidth:    narrow-module width for LINEAR symbols (px)
        70,                         // barHeight:   bar height for LINEAR symbols (px)
        2.0,                        // wideRatio:   wide-to-narrow ratio (wide-ratio coded formats)
        4,                          // moduleSize:  module size for MATRIX symbols (px)
        Color.BLACK, Color.WHITE,   // foreground / background
        10,                         // quietZone:   quiet zone per side, in modules (0 = none)
        14);                        // fontSize:    HRI label font size (px)

BufferedImage img = BarcodeGenerator.of("EAN13").with(spec).toImage("789100031550");
```

**Validated bounds** (the canonical constructor throws `IllegalArgumentException` outside them —
this is intentional DoS hardening, do not bypass it for untrusted input):

| Field | Range |
|---|---|
| `barWidth` | 0 (format default) or 1 … `MAX_BAR_WIDTH` (100) |
| `barHeight` | 0 (format default) or 1 … `MAX_BAR_HEIGHT` (10 000) |
| `moduleSize` | 0 (format default) or 1 … `MAX_MODULE_SIZE` (100) |
| `wideRatio` | 0 (format default) or ≥ 1.0 |
| `quietZone` | 0 … `MAX_QUIET_ZONE` (100) |
| `fontSize` | 1 … `MAX_FONT_SIZE` (200) |

Presets: `RenderSpec.linearDefaults()` / `RenderSpec.matrixDefaults()` — both use `0` (the "use the
format's registered geometry" sentinel) for the geometry fields, with quiet 10 and font 14.
`null` colors fall back to black on white.

**Per-kind semantics (avoid wrong expectations):**

- **Linear formats** keep their registered geometry (x-dimension, bar height, wide ratio) when the
  spec uses the 0 sentinel. A non-zero `barWidth` (px per narrow module), `barHeight` or
  `wideRatio` in the spec overrides the registered geometry; `moduleSize` is not used on this path.
- **Matrix formats** use `moduleSize` (px per module; 0 falls back to the historical default of 4),
  `quietZone` (modules per side) and the colors.
- EAN/UPC labels are drawn digit-by-digit in fixed canonical slots, so label geometry is stable
  across platforms and font metrics.

## 6. Exceptions and error handling

```
BarcodeException (checked)
└── InvalidSymbolException        — input cannot be represented (length, characters, range)
    └── UnsupportedTextException  — valid alphabet but not for the chosen mode (e.g. letters on numeric-only)
```

- `null`/empty text → `InvalidSymbolException` (linear) / `UnsupportedTextException` (matrix).
- Text starting or ending with **whitespace** → rejected with a checked exception on every format
  (it almost always indicates a data-entry mistake; inner spaces stay valid where the format
  accepts them).
- Unknown format id → **`IllegalArgumentException`** (runtime) from `BarcodeGenerator.of(id)` /
  `BarcodeRegistry.get(id)`. When the id comes from user input, check
  `BarcodeRegistry.getInstance().contains(id)` first.
- Recommended mapping for services: `BarcodeException` → user-facing 4xx-style error message;
  `IllegalArgumentException` → programming/configuration error (5xx / bug).

## 7. Input rules

- Text length is capped at `LinearBarcodeFormat.DEFAULT_MAX_TEXT_LENGTH` = **4000** chars
  (`InvalidSymbolException` above). Override globally with `LinearBarcodeFormat.setMaxTextLength(n)`
  / `resetMaxTextLength()` — it is **process-global**: set it once at startup, never per request
  in concurrent applications.
- Each symbology accepts only its own alphabet; violations throw `UnsupportedTextException`
  (e.g. digits-only formats, Codabar's `A-D/-.$/+` set, Data Matrix ISO-8859-1 bytes).
  Prefer `CODE39EXT`, `CODE128`, QRCode, Data Matrix (Latin-1) or Aztec (ECI) for arbitrary text.
- **Codabar start/stop:** A, B, C, D are the start/stop characters. Text that begins and ends with
  one of them (case-insensitive) uses them as start/stop; other text is wrapped in the historical
  `A...B` default. `"A40156C"` therefore encodes payload `40156` between A and C, and `"A40156B"`
  is the same symbol as `"40156"`.
- **QRCode charset:** the registered `QRCODE` format uses `QRCodeEncoder.AUTO_CHARSET` — text that
  fits ISO-8859-1 encodes without an ECI (Latin-1, the historical default); anything else switches
  to UTF-8 with an ECI announcement, so no character is silently lost. An explicit
  `withCharset(StandardCharsets.ISO_8859_1)` rejects non-Latin-1 text with
  `UnsupportedTextException`; `withCharset(StandardCharsets.UTF_8)` always announces ECI 26.
  `QrEccLevel` (L/M/Q/H) lives in the exported `org.bars4j.encode.api` package.
- **QRCode mixed-mode segmentation (2.2.0):** mixed-alphabet text is split into numeric/
  alphanumeric/byte segments with minimal bit cost per symbol version (pure inputs and Kanji keep
  producing exactly the single-segment symbol). Mixed-text symbols can be smaller than before;
  the decoded content is unchanged.
- 2D formats auto-select modes/versions; do not pre-compute capacities yourself.

## 8. Custom formats

Register on the singleton registry — duplicate ids are rejected, built-ins **cannot be shadowed**:

```java
BarcodeRegistry.getInstance().register(new MatrixBarcodeFormat(
        myMatrixEncoder,            // implements org.bars4j.encode.api.MatrixEncoder
        new MatrixRenderer(),       // org.bars4j.render.matrix.MatrixRenderer
        new FormatSpec("MY2D", "My 2D", SymbolKind.MATRIX, false, false, false)));
```

SPI packages (exported): `org.bars4j.encode.api` (`BarcodeEncoder`, `LinearEncoder`,
`MatrixEncoder`), `org.bars4j.render.linear`, `org.bars4j.render.matrix`,
`org.bars4j.symbol` (`BarcodeSymbol`, `LinearSymbol`, `MatrixSymbol`, `SymbolKind`), and
`org.bars4j.format` (`BarcodeFormat`, `FormatSpec`, `LinearBarcodeFormat`, `MatrixBarcodeFormat`).

## 9. JPMS / module-system notes

Module name: **`org.bars4j`** (`requires transitive java.desktop` — add `requires org.bars4j;` in your
`module-info.java`; `java.desktop` comes transitively, no need to name it).

- **Exported:** `org.bars4j.api`, `org.bars4j.demo`, `org.bars4j.encode.api`, `org.bars4j.format`,
  `org.bars4j.render`, `org.bars4j.render.linear`, `org.bars4j.render.matrix`, `org.bars4j.symbol`.
- **Internal — do not import** (not exported; reflection into them is not part of the contract):
  `org.bars4j.encode.linear`, `org.bars4j.encode.matrix.*`, `org.bars4j.util`.
- `FormatSpec.kind()` is usable from modular applications (it returns `org.bars4j.symbol.SymbolKind`,
  exported since 2.2.0); the boolean capability flags (`supportsCheckDigit`, `allowsText`,
  `allowsWideRatio`) remain the stable summary for capability checks.

## 10. Thread safety

- `BarcodeGenerator`, `RenderSpec` and the format objects are immutable — share them freely.
- `BarcodeRegistry` methods are `synchronized`.
- `LinearBarcodeFormat.setMaxTextLength` is process-global (see §7).

## 11. Building and verifying (contributors)

```sh
mvn test     # unit tests
mvn verify   # full verification, incl. the PerformanceIT throughput/latency gate
mvn exec:java                                            # QRCodeDemo
mvn exec:java -Dexec.mainClass=org.bars4j.demo.SimpleDemo # all formats
mvn exec:java -Dexec.mainClass=org.bars4j.demo.SwingDemo  # Swing UI
mvn exec:java -Dexec.mainClass=org.bars4j.demo.Ean13FontSizeDemo # EAN-13 label font sizes
```

The jar is a **library** (no `Main-Class`): `java -jar target/bars4j-*.jar` does not work.

### Publishing channels

| Channel | Trigger | Target |
|---|---|---|
| GitHub Packages (`maven-publish.yml`) | release published | `mvn deploy` → `maven.pkg.github.com` (uses the pom's `<distributionManagement>`) |
| Maven Central (`maven-central.yml`) | release published / manual | `mvn deploy -Pcentral` → Sonatype Central Portal (namespace `io.github.ronison`) |
| npm (`node-publish.yml`) | release published / `node-v*` tag | `@bars4j/core` |

**Maven Central specifics** (everything lives in the pom's `central` profile): the profile adds the
`-javadoc` jar, GPG signatures and the `central-publishing-maven-plugin`. Requires repository
secrets `CENTRAL_USERNAME`/`CENTRAL_PASSWORD` (Portal user token) and
`GPG_PRIVATE_KEY`/`GPG_PASSPHRASE`, plus the `io.github.ronison` namespace verified in the Central
Portal (free GitHub namespace, no domain needed).
With `autoPublish=true` + `waitUntil=published` a validated deployment is published automatically
(the 1.2.0 first release was confirmed manually on the Portal). Components on Central are
immutable — never re-publish a version that is already there.

## 12. Pitfall checklist (TL;DR)

1. Always catch `BarcodeException` around `toImage`/`toSvg`/`toHtml`/`checkSum`.
2. Validate user-supplied format ids with `registry.contains(id)` — unknown ids throw
   `IllegalArgumentException`.
3. EAN-13 wants 12 **or** 13 digits (not 11); ITF-14 wants 13 **or** 14.
4. Web page → `toHtml`; SVG file → `toSvg`; AWT/print pipeline → `toImage`.
5. PNG export: use `javax.imageio.ImageIO`, not the internal `ImageUtil`.
6. `POSTNET` draws no label; `EAN5` has no check digit.
7. Never relax the `RenderSpec` bounds or the text-length cap for untrusted input — they are
   deliberate DoS hardening.
8. Don't import `org.bars4j.encode.matrix.*`, `org.bars4j.encode.linear`, `org.bars4j.symbol`
   or `org.bars4j.util` — internal API, not covered by compatibility guarantees.
9. There is no `BOLETO`/`FEBRABAN` format id: build business layouts with
   `withCheckDigitSpec`/`withFixedLength`/`withShowText` (see §3).
