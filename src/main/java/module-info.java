/**
 * Bars4J: pure Java barcode library with self-contained linear (1D), QRCode, Data Matrix, PDF417
 * and Aztec encoders. No runtime dependency other than the JDK's {@code java.desktop} module for
 * rendering.
 *
 * <p>Only the public API surface is exported; the {@code encode.linear}, {@code encode.matrix.*}
 * and {@code util} packages are internal implementation details (accessible via reflection is not
 * part of the contract). {@code org.bars4j.symbol} is public API: {@code BarcodeSymbol},
 * {@code LinearSymbol} and {@code MatrixSymbol} appear in the signatures of exported types
 * ({@code LinearEncoder}, {@code MatrixEncoder}, {@code FormatSpec.kind()}), so third-party
 * encoders cannot be written without it.
 */
module org.bars4j {
    // Transitive: BufferedImage/Color appear in the exported API signatures, so readers of the
    // API need the java.desktop module without naming it (annotating any module requires it).
    requires transitive java.desktop;
    requires java.logging;

    exports org.bars4j.api;
    exports org.bars4j.demo;
    exports org.bars4j.encode.api;
    exports org.bars4j.format;
    exports org.bars4j.render;
    exports org.bars4j.render.linear;
    exports org.bars4j.render.matrix;
    exports org.bars4j.symbol;
}
