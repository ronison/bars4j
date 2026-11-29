import type { MatrixSymbol } from "../../symbol/matrix-symbol.ts";
import type { BarcodeEncoder } from "./barcode-encoder.ts";
import type { QrEccLevel } from "./qr-ecc-level.ts";

/**
 * Encoder of matrix (2D) symbols, such as QRCode.
 *
 * Port of {@code org.bars4j.encode.api.MatrixEncoder}.
 */
export interface MatrixEncoder extends BarcodeEncoder<MatrixSymbol> {
  /**
   * Returns an encoder of the same family that uses the given character set.
   * Only the QRCode encoder supports it.
   *
   * @throws Error when the format does not support a charset choice
   */
  withCharset?(charset: string): MatrixEncoder;

  /**
   * Returns an encoder of the same family that uses the given QRCode error correction level.
   * Only the QRCode encoder supports it.
   *
   * @throws Error when the format does not support an ECC level choice
   */
  withEcc?(ecc: QrEccLevel): MatrixEncoder;
}
