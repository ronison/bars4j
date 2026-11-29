import { BitSemantics } from "../../format/bit-semantics.ts";
import type { LinearSymbol } from "../../symbol/linear-symbol.ts";
import type { LinearEncoder } from "../api/barcode-encoder.ts";
import { InvalidSymbolException } from "../api/invalid-symbol-exception.ts";
import { Interleaved2of5Encoder } from "./interleaved2of5-encoder.ts";

/**
 * Native FEBRABAN boleto encoder: an Interleaved 2 of 5 symbol of exactly 44 numeric digits,
 * with no I2of5 check digit. The barcode's own general check digit (the FEBRABAN DV, modulo 11
 * over the 43 digits other than position 5) lives inside the number at position 5.
 *
 * <p>The {@link #computeCheckSum} returned value is the FEBRABAN general DV computed over a
 * 43-digit payload; {@link #completeLength} is 44, so a 44-digit input is kept verbatim and a
 * 43-digit payload gets the DV appended at position 5.
 *
 * Port of {@code org.bars4j.encode.linear.BoletoEncoder}.
 */
export class BoletoEncoder implements LinearEncoder {
  /** Barcode length: 44 digits including the general DV at position 5. */
  static readonly COMPLETE_LENGTH = 44;

  private readonly i2of5 = new Interleaved2of5Encoder();

  encode(text: string): LinearSymbol {
    if (text == null || text.length !== BoletoEncoder.COMPLETE_LENGTH) {
      throw new InvalidSymbolException(`[BOLETO] Invalid text length (${text == null ? "null" : text.length}): exactly ${BoletoEncoder.COMPLETE_LENGTH} digits are required.`);
    }
    for (let i = 0; i < text.length; i++) {
      if (!/\d/.test(text.charAt(i))) {
        throw new InvalidSymbolException("[BOLETO] Only numbers are supported.");
      }
    }
    // The general DV lives at position 5 (index 4) and is excluded from its own calculation:
    // recompute it over the other 43 digits and reject a mismatch (the format facade keeps a
    // complete code verbatim, so this is the only place the digit gets validated).
    const payload43 = text.substring(0, 4) + text.substring(5);
    const expected = generalDv(payload43);
    if (Number(text.charAt(4)) !== expected) {
      throw new InvalidSymbolException(`[BOLETO] Invalid general check digit (DV) at position 5: expected ${expected} but was ${text.charAt(4)}.`);
    }
    return this.i2of5.encode(text);
  }

  /**
   * The FEBRABAN general DV (modulo 11, weights 2-9 right to left; the result is 1 for remainders
   * 0, 1 or 10) over a 43-digit payload (the 44-digit code without position 5).
   */
  computeCheckSum(text: string): string {
    if (text == null || text.length !== BoletoEncoder.COMPLETE_LENGTH - 1) {
      throw new InvalidSymbolException(`[BOLETO] Invalid payload length (${text == null ? "null" : text.length}): exactly ${BoletoEncoder.COMPLETE_LENGTH - 1} digits are required.`);
    }
    for (let i = 0; i < text.length; i++) {
      if (!/\d/.test(text.charAt(i))) {
        throw new InvalidSymbolException("[BOLETO] Only numbers are supported.");
      }
    }
    return String(generalDv(text));
  }

  completeLength(): number {
    return BoletoEncoder.COMPLETE_LENGTH;
  }

  /**
   * The complete 44-digit code for a 43-digit payload: the payload with the FEBRABAN general DV
   * inserted at position 5 (the DV's own position is excluded from its calculation).
   */
  applyCheckDigit(text: string): string {
    const dv = this.computeCheckSum(text);
    return text.substring(0, 4) + dv + text.substring(4);
  }
}

/** The FEBRABAN general DV of the 43-digit payload. */
export function generalDv(payload43: string): number {
  let total = 0;
  let weight = 2;
  for (let i = payload43.length - 1; i >= 0; i--) {
    total += Number(payload43.charAt(i)) * weight;
    weight = weight === 9 ? 2 : weight + 1;
  }
  const dv = 11 - (total % 11);
  if (dv === 0 || dv === 10 || dv === 11) {
    return 1;
  }
  return dv;
}
