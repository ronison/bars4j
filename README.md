# Bars4J - A simple, fast and effective way to include barcodes in java applications.

[![License: Apache-2.0](https://img.shields.io/badge/license-Apache--2.0-blue.svg)](LICENSE)
[![Maven Central](https://img.shields.io/maven-central/v/io.github.ronison/bars4j.svg)](https://central.sonatype.com/artifact/io.github.ronison/bars4j)
[![npm version](https://img.shields.io/npm/v/@bars4j/core.svg)](https://www.npmjs.com/package/@bars4j/core)
[![npm downloads](https://img.shields.io/npm/dm/@bars4j/core.svg)](https://www.npmjs.com/package/@bars4j/core)
[![Node CI](https://github.com/ronison/bars4j/actions/workflows/node-ci.yml/badge.svg)](https://github.com/ronison/bars4j/actions/workflows/node-ci.yml)
[![Maven Package](https://github.com/ronison/bars4j/actions/workflows/maven-publish.yml/badge.svg)](https://github.com/ronison/bars4j/actions/workflows/maven-publish.yml)
[![Quality gate status](https://sonarcloud.io/api/project_badges/measure?project=ronison_bars4j&metric=alert_status)](https://sonarcloud.io/summary/new_code?id=ronison_bars4j)

This project aims to create a java library (framework) for barcode creation. It is a revival of an old project I had at SourceForge, called JBarcode and now it has been renamed to Bars4J. The main features are support for a wide variety of standards, simplicity of including barcodes in Java applications and high performance with low memory consumption.

Barcodes Supported: EAN13, EAN8, UPCA, UPCE, Codabar, Code 11, Code 128, Code 39, Code 39 Extended, Code 93, Code 93 Extended, Standard 2of5, Interleaved 2of5, ITF-14, IATA 2of5, Datalogic 2of5, Matrix 2of5, MSI Plessey, PostNet, QRCode (2D), Data Matrix (2D), PDF417 (2D) and Aztec (2D). Business layouts (e.g. the FEBRABAN boleto barcode) are configured on a generic symbology through parameters — see the AGENTS.md §3 note.

## Quick Start

Bars4J is available for **Java** (this repository) and for **Node.js / TypeScript**
([`@bars4j/core`](https://www.npmjs.com/package/@bars4j/core) on npm). Both expose the same unified
entry point — `BarcodeGenerator.of("<format id>")` — and render to SVG or to a raster image.

### Java

Requires **JDK 17+**.

Download the jar from the [releases page](https://github.com/ronison/bars4j/releases)
(`bars4j-<version>.jar`, plus the `-sources` jar) and add it to your classpath, or build it from
source:

```
git clone https://github.com/ronison/bars4j.git
cd bars4j
mvn package      # produces target/bars4j-<version>.jar and target/bars4j-<version>-sources.jar
```

It is published to the **Maven Central repository**:

```xml
<dependency>
  <groupId>io.github.ronison</groupId>
  <artifactId>bars4j</artifactId>
  <version>2.2.0</version> <!-- check the latest release -->
</dependency>
```

> **Migration note:** releases up to 1.1.0 were published to GitHub Packages as
> `org.bars4j:bars4j`. From 1.2.0 the Maven coordinate is `io.github.ronison:bars4j` (the verified
> GitHub namespace on Maven Central). Java packages and the JPMS module name remain `org.bars4j.*` —
> only the Maven coordinate changed.

And also to GitHub Packages (`maven.pkg.github.com/ronison/bars4j`):

```xml
<dependency>
  <groupId>io.github.ronison</groupId>
  <artifactId>bars4j</artifactId>
  <version>2.2.0</version>
</dependency>
```

```java
import java.awt.image.BufferedImage;
import org.bars4j.api.BarcodeGenerator;

BarcodeGenerator generator = BarcodeGenerator.of("EAN13");
String svg = generator.toSvg("789100031550");            // standalone SVG document
String html = generator.toHtml("789100031550");          // SVG snippet for inline HTML embedding
BufferedImage image = generator.toImage("789100031550"); // AWT image
```

### HTML embedding

`toHtml` returns an SVG snippet ready to be pasted directly into a web page — no XML prologue, with
a `viewBox` (so it scales with its container), `role="img"` and an `aria-label`:

```java
String html = BarcodeGenerator.of("CODE128").toHtml("Bars4J-128");
// <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 129 76" ...>...</svg>

String sized = BarcodeGenerator.of("CODE128").toHtml("Bars4J-128", 300, 100); // explicit px size
```

### Custom label font size

The `fontSize` field of the `RenderSpec` controls the human-readable label size (default 14, bounds
1–200). It is honoured by every output path — the SVG document style, the HTML snippet style and
the raster label — and the SVG canvas height grows with it:

```java
import java.awt.Color;
import org.bars4j.render.RenderSpec;

RenderSpec spec = new RenderSpec(
        1,            // barWidth (ignored by linear formats; geometry comes from the format)
        70,           // barHeight (idem)
        2.0,          // wideRatio (idem)
        4,            // moduleSize (matrix symbols only)
        Color.BLACK, Color.WHITE,
        10,           // quiet zone
        20);          // label font size (px)

String svg = BarcodeGenerator.of("EAN13").with(spec).toSvg("789100031550");
// <style>text{font-family: 'Courier New', monospace;font-size: 20px;}</style>
```

Note that in the linear formats the spec's `barWidth`/`barHeight`/`moduleSize` are ignored (the
registered geometry is kept); only `foreground`, `background`, `quietZone` and `fontSize` apply.
See `org.bars4j.demo.Ean13FontSizeDemo` for a runnable comparison of font sizes 10/14/20/28.

### Node.js / TypeScript

Requires **Node.js 22.18+** — it runs the TypeScript sources directly, with no build step.

```sh
npm install @bars4j/core
```

Human-readable labels on raster images use an optional font backend:

```sh
npm install @napi-rs/canvas
```

```ts
import { BarcodeGenerator, encodePng } from "@bars4j/core";

const svg = BarcodeGenerator.of("EAN13").toSvg("789100031550");
const image = BarcodeGenerator.of("EAN13").toImage("789100031550"); // ARGB image buffer
const png = encodePng(image);                                       // Uint8Array (no native dependency)
```

See [`node/README.md`](node/README.md) for the full format list, the `bars4j` CLI and the demos,
and [`docs/performance.md`](docs/performance.md) for the performance and load-capacity analysis
(latency, concurrency model, sizing profiles and deployment recommendations).

## Simple and fast

To use the library just import the jar and follow the examples below:

Image Format:
```
...
//Creates a EAN13 barcode
BarcodeGenerator generator = BarcodeGenerator.of("EAN13");

//Export as IMG
BufferedImage img = generator.toImage("079357367940");
...
```

SVG Format:
```
...
//Creates a Code128 barcode
BarcodeGenerator generator = BarcodeGenerator.of("CODE128");

//Export as SVG
String svg = generator.toSvg("Bars4J Code 128");

//Export as inline HTML/SVG snippet
String html = generator.toHtml("Bars4J Code 128");
...
```

## QRCode (2D)

QRCode is generated through the unified format registry, which returns a matrix symbol. It supports
versions 1-40, error correction levels L/M/Q/H and the numeric, alphanumeric, byte and Kanji modes.
The implementation is self-contained: there is no runtime dependency on any external QR library
(ZXing is only used in the tests for cross-validation).

```
...
//Creates a QRCode barcode
BarcodeGenerator generator = BarcodeGenerator.of("QRCODE");

//Export as IMG
BufferedImage img = generator.toImage("Bars4J");

//Export as SVG
String svg = generator.toSvg("Bars4J");
...
```

## Data Matrix (2D)

Data Matrix (ECC200) is also available through the unified registry. It supports the standard square
and rectangular symbols with full Reed-Solomon error correction and interleaving, using ASCII
encodation (ISO-8859-1 input). Like the QRCode implementation it has no runtime dependency.

```
...
//Creates a Data Matrix barcode
BarcodeGenerator generator = BarcodeGenerator.of("DATAMATRIX");

//Export as IMG
BufferedImage img = generator.toImage("Bars4J");

//Export as SVG
String svg = generator.toSvg("Bars4J");
...
```

## PDF417 (2D)

PDF417 (ISO/IEC 15438) is available through the unified registry. It supports the text, byte and
numeric compaction modes (with automatic selection), error-correction levels 0-8 and the full
range of symbol sizes. Like the other 2D formats it has no runtime dependency.

```
...
//Creates a PDF417 barcode
BarcodeGenerator generator = BarcodeGenerator.of("PDF417");

//Export as IMG
BufferedImage img = generator.toImage("Bars4J");

//Export as SVG
String svg = generator.toSvg("Bars4J");
...
```

## Aztec (2D)

Aztec (ISO/IEC 24778) is available through the unified registry. It supports compact and full
symbols, all five modes of the high-level encoder, automatic error-correction selection and
automatic layer detection. It also has no runtime dependency.

```
...
//Creates an Aztec barcode
BarcodeGenerator generator = BarcodeGenerator.of("AZTEC");

//Export as IMG
BufferedImage img = generator.toImage("Bars4J");

//Export as SVG
String svg = generator.toSvg("Bars4J");
...
```

The same `BarcodeGenerator.of("<format id>")` entry point works for every registered format,
e.g. `BarcodeGenerator.of("EAN13").toSvg("789100031550")`. The list of ids is available from
`BarcodeRegistry.getInstance().ids()`. Every format also supports `toHtml(...)`, which returns the
SVG snippet for inline HTML embedding (see [HTML embedding](#html-embedding)).

## ITF-14 (GS1 GTIN-14)

ITF-14 encodes the 14-digit GS1 Identification Key (13 data digits followed by the GS1 mod-10 check
digit) with the Interleaved 2 of 5 symbology, framed by the mandatory GS1 bearer bars (a horizontal
bar above and below the symbol spanning the whole symbol, including the quiet zones). The
human-readable label uses the ITF-14 HRI mask `0 00 00000 00000 0` (e.g. `1 54 00141 28876 3`).

```
...
//Creates an ITF-14 barcode
BarcodeGenerator generator = BarcodeGenerator.of("ITF14");

//Export as IMG (13 data digits: the check digit is computed and appended)
BufferedImage img = generator.toImage("1540014128876");

//Export as SVG (complete 14-digit code: the check digit is validated)
String svg = generator.toSvg("15400141288763");
...
```

The input may be either the 13 data digits or the complete 14-digit code; a wrong check digit or an
invalid length is rejected with an `InvalidSymbolException`.

### Check digits

For the formats with an external check digit (EAN-13, EAN-8, UPC-A, UPC-E and ITF-14) the input may
be given either as the payload alone or as the complete code including its check digit:

* **payload only** — the check digit is computed and appended before encoding
  (`EAN13`: 12 digits, `EAN8`: 7, `UPCA`: 11, `UPCE`: 7, `ITF14`: 13);
* **complete code** — the supplied check digit is validated and kept verbatim
  (13, 8, 12, 8 and 14 digits respectively); a wrong check digit is rejected with an
  `InvalidSymbolException`.

The `BarcodeGenerator` facade accepts both forms. Each raw encoder exposes `completeLength()` for
the full length; `UpcaEncoder` also provides `convertUPCAtoUPCE(...)` and `UpceEncoder` provides
`convertUPCEtoUPCA(...)` for the UPC-A ⇄ UPC-E conversions.

## Rendering options

Every format accepts a `RenderSpec` with the colours (foreground/background), the quiet zone
width and the human-readable label font size:

```java
RenderSpec spec = new RenderSpec(
        1,                          // bar/module width for linear symbols (px)
        70,                         // bar height (px)
        2.0,                        // wide-to-narrow ratio
        4,                          // module size for matrix symbols (px)
        Color.BLACK, Color.WHITE,   // foreground / background
        10,                         // quiet zone (modules per side for linear and matrix symbols)
        14);                        // human-readable label font size (px)

BufferedImage img = BarcodeGenerator.of("EAN13").with(spec).toImage("789100031550");
```

`RenderSpec.linearDefaults()` / `RenderSpec.matrixDefaults()` provide the standard presets.
The human-readable digits of the EAN/UPC formats are drawn digit-by-digit in fixed slots (the
canonical HRI positions), so the label geometry is stable across platforms and JDK font metrics.

## Building and running the demos

Build and run the tests:

```
mvn test
```

Run the full verification, including the automated performance gate:

```
mvn verify
```

`mvn verify` also runs `PerformanceIT`, which measures image throughput and tail latency
(p50/p99) for every registered format and fails the build if any format falls below a conservative
budget. The measured numbers are printed to the build log. The gate is intentionally generous so it
catches large regressions (e.g. losing the bulk-raster path in `MatrixRenderer`) without being flaky
on slower CI machines; see `src/test/java/org/bars4j/PerformanceIT.java` to tune the thresholds.

`mvn verify` also generates the JaCoCo coverage report (report only, no build-failing threshold)
at `target/site/jacoco/index.html`.

Run the demos (output is written to `./images`). `mvn exec:java` runs `QRCodeDemo` by default;
pass `-Dexec.mainClass=...` to run another one:

```
mvn exec:java                                                # QRCodeDemo
mvn exec:java -Dexec.mainClass=org.bars4j.demo.SimpleDemo     # all 1D formats + QRCode
mvn exec:java -Dexec.mainClass=org.bars4j.demo.SwingDemo      # Swing UI
```

Alternatively, run a demo class directly from `target/classes`:

```
mvn compile
java -cp target/classes org.bars4j.demo.QRCodeDemo
```

> Note: `java -jar target/bars4j-*.jar` does not work because this is a library jar (it has no
> `Main-Class`). Use one of the commands above.

### Desktop demo (Swing)

`SwingDemo` is an interactive desktop application:

```
mvn exec:java -Dexec.mainClass=org.bars4j.demo.SwingDemo
```

* pick any registered format (1D or 2D) from the format list;
* edit the content and the format-specific options — the preview updates in real time;
* **linear** options: x-dimension, bar height, wide ratio, quiet zone, label font size,
  human-readable text, check digit;
* **matrix** options: module size;
* **colours** (1D and 2D): foreground and background;
* zoom the preview with the mouse wheel (double-click resets the zoom);
* **Print…** sends the barcode to a printer (scaled to fit and centred on the page);
* **Export PNG…** / **Export SVG…** save the current result.

## SVG Barcode Samples

### EAN / UPC

| EAN13 | EAN8 | UPCA | UPCE |
|----------|:-------------:|:------:|------|
<img src="images/EAN13.svg" height="100" /> | <img src="images/EAN8.svg" height="100" /> | <img src="images/UPCA.svg" height="100" /> | <img src="images/UPCE.svg" height="100" /> |

### Codes
| Code 39 | Code 39 Extended |
|----------|-------------|
| <img src="images/Code39.svg" height="100" /> | <img src="images/Code39Ext.svg" height="100" /> |

| Code 93 | Code 93 Extended |
|----------|-------------|
| <img src="images/Code93.svg" height="100" /> | <img src="images/Code93Ext.svg" height="100" /> |

| Codabar | Code 11 | 
|----------|-------------|
| <img src="images/Codabar.svg" height="100" /> | <img src="images/Code11.svg" height="100" /> |

| Code 128 | MSI Plessey | 
|----------|-------------|
| <img src="images/Code128.svg" height="100" /> | <img src="images/MSIPlessey.svg" height="100" /> |

### ITF

| Standard 2of5 | Interleaved 2of5 | ITF-14 |
|----------|-------------|-------------|
| <img src="images/Standard2of5.svg" height="100" /> | <img src="images/Interleaved2of5.svg" height="100" /> | <img src="images/ITF14.svg" height="100" /> | 

| IATA 2of5 | Matrix 2of5 | Datalogic 2of5 |
|----------|-------------|----------|
| <img src="images/IATA2of5.svg" height="100" /> |<img src="images/Matrix2of5.svg" height="100" /> |  <img src="images/Datalogic2of5.svg" height="100" /> |

### PostNet
<img src="images/PostNet.svg" height="30" />

### QRCode (2D)
<img src="images/QRCode.svg" height="150" />

### Data Matrix (2D)
<img src="images/DataMatrix.svg" height="150" />

### PDF417 (2D)
<img src="images/PDF417.svg" width="250" height="100" />

### Aztec (2D)
<img src="images/Aztec.svg" height="150" />
