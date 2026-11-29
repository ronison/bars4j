package org.bars4j.encode.api;

import java.nio.charset.Charset;

import org.bars4j.symbol.MatrixSymbol;

/** Encoder of matrix (2D) symbols, such as QRCode. */
public interface MatrixEncoder extends BarcodeEncoder<MatrixSymbol> {

    /**
     * Returns an encoder of the same family that uses the given byte-mode character set. Supported
     * by the encoders that understand a charset (QRCode, Aztec).
     *
     * @throws UnsupportedOperationException when the format does not support a charset choice
     */
    default MatrixEncoder withCharset(Charset charset) {
        throw new UnsupportedOperationException("This format does not support a charset choice");
    }

    /**
     * Returns an encoder of the same family that uses the given QRCode error correction level.
     * Only the QRCode encoder supports it.
     *
     * @throws UnsupportedOperationException when the format is not QRCode
     */
    default MatrixEncoder withEcc(QrEccLevel ecc) {
        throw new UnsupportedOperationException("This format does not support an ECC level choice");
    }
}
