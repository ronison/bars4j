package org.bars4j.encode.api;

import org.bars4j.symbol.LinearSymbol;
/** Encoder of linear (1D) symbols. */
public interface LinearEncoder extends BarcodeEncoder<LinearSymbol> {

    /**
     * Length of a complete symbol including its external check digit, or {@code -1} when the
     * format is variable length or has no external check value.
     *
     * <p>Used by the format facade to tell a payload (check digit still to be appended) from a
     * complete code (check digit already supplied and therefore to be validated/kept verbatim).
     */
    default int completeLength() {
        return -1;
    }

    /**
     * Returns the complete code for the given payload: the text with the external check digit
     * applied. The default appends {@link #computeCheckSum} at the end; symbologies that place the
     * check digit elsewhere (e.g. the FEBRABAN boleto DV at position 5) override this.
     */
    default String applyCheckDigit(String text) throws BarcodeException {
        return text + computeCheckSum(text);
    }
}
